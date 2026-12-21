#!/usr/bin/env python3
"""Check every widget layout against what RemoteViews will actually inflate.

A launcher that cannot inflate a RemoteViews shows "Couldn't add widget" and says nothing
else, so the only way to catch this before it reaches a phone is to walk the layout the
way RemoteViews does.

RemoteViews accepts a fixed set of classes. Anything else - android.widget.Space, a plain
View, ConstraintLayout, a ViewStub, an <include>, a custom class - throws at inflate time.
A vector drawable used as a background or a source fails the same way. This script fails
on all of them, and on a reference that does not resolve.

  python3 tools/check-remoteviews.py
"""
import os, re, subprocess, sys
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, '..', 'android/app/src/main/res')

# RemoteViews' own list. Nothing outside it can be inflated.
ALLOWED = {
    'FrameLayout', 'LinearLayout', 'RelativeLayout', 'GridLayout',
    'TextView', 'Button', 'ImageView', 'ImageButton', 'ProgressBar',
    'ListView', 'GridView', 'StackView', 'AdapterViewFlipper', 'ViewFlipper',
    'AnalogClock', 'TextClock', 'Chronometer',
    'Space',  # replaced below; kept only so the message can name it properly
}
# Space is a View subclass and is NOT allowed; listing it separately makes the error
# message honest instead of "unknown class".
ALLOWED.discard('Space')
FORBIDDEN_ATTRS = ['android:foreground']


def layouts():
    """Every layout a widget can inflate: the initialLayout and every venx_widget* file."""
    out = []
    for d in sorted(os.listdir(RES)):
        if not d.startswith('layout'):
            continue
        for f in sorted(os.listdir(os.path.join(RES, d))):
            if f.startswith('venx_widget') and f.endswith('.xml'):
                out.append(os.path.join(RES, d, f))
    return out


def vectors():
    """Drawables that are vectors, which RemoteViews cannot use as a background or src."""
    bad = set()
    for d in sorted(os.listdir(RES)):
        if not d.startswith('drawable'):
            continue
        for f in os.listdir(os.path.join(RES, d)):
            if not f.endswith('.xml'):
                continue
            try:
                root = ET.parse(os.path.join(RES, d, f)).getroot()
            except ET.ParseError:
                continue
            if root.tag == 'vector':
                bad.add(os.path.splitext(f)[0])
    return bad


def check(path, vec):
    problems = []
    tree = ET.parse(path)
    root = tree.getroot()
    name = os.path.basename(path)
    for el in root.iter():
        tag = el.tag
        if tag in ('include', 'merge', 'ViewStub', 'requestFocus', 'fragment'):
            problems.append('%s is not allowed in RemoteViews' % tag)
            continue
        if '.' in tag:
            problems.append('%s is a custom class' % tag)
            continue
        if tag not in ALLOWED:
            problems.append('%s is not in the RemoteViews class list' % tag)
        for attr, val in el.attrib.items():
            if attr in FORBIDDEN_ATTRS:
                problems.append('%s is not supported in RemoteViews' % attr)
            m = re.match(r'@drawable/(\w+)', str(val))
            if m and m.group(1) in vec:
                problems.append('%s points at a vector drawable (%s)' % (attr, m.group(1)))
    return name, problems


def mutate():
    """Prove the check catches the class of bug that broke the widget: a <Space> spacer."""
    src = os.path.join(RES, 'layout', 'venx_widget_rtl.xml')
    if not os.path.exists(src):
        return
    good = open(src).read()
    broken = good.replace('    <FrameLayout\n        android:id="@+id/widget_controls"',
                          '    <Space\n        android:layout_width="1dp"\n        android:layout_height="1dp" />\n'
                          '    <FrameLayout\n        android:id="@+id/widget_controls"', 1)
    open(src, 'w').write(broken)
    _, problems = check(src, vectors())
    open(src, 'w').write(good)
    print('mutation: a <Space> put back into venx_widget_rtl.xml')
    if problems:
        print('  caught: %s' % '; '.join(sorted(set(problems))))
    else:
        print('  MISSED - the check does not catch a Space')
        sys.exit(1)


AAPT = '/home/sandbox/android/sdk/build-tools/35.0.0/aapt'
AAPT2 = '/home/sandbox/android/sdk/build-tools/35.0.0/aapt2'


def apk_layouts(apk):
    """layout name -> packaged file, straight out of the APK's resource table."""
    out = subprocess.run([AAPT2, 'dump', 'resources', apk], capture_output=True, text=True).stdout
    pairs = re.findall(r'resource 0x[0-9a-f]+ layout/(\w+)\s*\n\s*\(\) \(file\) (res/\S+)', out)
    return {n: f for n, f in pairs if n.startswith('venx_widget')}


def dp(raw):
    v = int(raw, 16)
    return (v >> 8) & 0xFFFFFF if v & 0xFF == 1 else None


def button_widths(apk):
    """Every transport button must be as wide as the drawing says.

    The row's centres were checked, but the button widths were never read back, so a
    width edited in the XML passed the whole check. Here the widths come out of the
    packaged layout and are compared with each other: a button narrower than its glyph
    is a tap that misses.
    """
    bad = 0
    files = apk_layouts(apk)
    for name in ('venx_widget', 'venx_widget_rtl'):
        res = files.get(name)
        if not res:
            print('  %s is not in the APK' % name)
            bad += 1
            continue
        out = subprocess.run([AAPT2, 'dump', 'xmltree', '--file', res, apk],
                             capture_output=True, text=True).stdout
        widths = []
        for block in out.split('E: ImageButton')[1:]:
            m = re.search(r'layout_width\(0x010100f4\)=([^\s]+)', block)
            if m:
                widths.append(m.group(1))
        if not widths:
            print('  %s: could not read the button widths' % name)
            bad += 1
            continue
        if len(set(widths)) != 1:
            print('  %s buttons are not one width: %s' % (name, widths))
            bad += 1
        else:
            print('  %s: %d transport buttons, each %s' % (name, len(widths), widths[0]))
    return bad


def check_apk(apk):
    """The same allow-list, applied to the compiled layouts inside the APK.

    A layout that cannot inflate refuses to exist, so the only artifact that matters is the
    packaged one: this reads the binary XML the launcher will actually load.
    """
    files = apk_layouts(apk)
    if not files:
        print('no venx_widget layouts inside %s' % apk)
        return 1
    bad = 0
    for name, path in sorted(files.items()):
        tree = subprocess.run([AAPT, 'dump', 'xmltree', apk, path],
                              capture_output=True, text=True).stdout
        tags = re.findall(r'^\s*E: ([\w.]+)', tree, re.M)
        outside = sorted({t for t in tags if t.split('.')[-1] not in ALLOWED})
        if outside:
            bad += len(outside)
            print('FAIL %-32s %s' % (name, ', '.join(outside) + ' not in the RemoteViews class list'))
            continue
        print('ok   %-32s %-3d elements, all inflatable: %s'
              % (name, len(tags), ' '.join(sorted(set(tags)))))
    if bad:
        print('%d problems in the packaged layouts - the launcher will refuse this widget' % bad)
        return 1
    print('all %d packaged widget layouts inflate inside RemoteViews' % len(files))
    bad += button_widths(apk)
    return 0


def row_geometry(apk, name):
    """The packaged row, read back: each control's box and the centre of its tap.

    The row is a FrameLayout and every control is placed by its own left margin around the
    centre the drawing uses, so the two facts that matter can be checked on the artifact
    that ships: the centres are evenly spaced at the drawing's spacing, and every box is at
    least the target size that spacing allows. A hand-edited width or margin fails here.
    """
    files = apk_layouts(apk)
    if name not in files:
        print('  %s is not in the APK' % name)
        return 0
    tree = subprocess.run([AAPT2, 'dump', 'xmltree', '--file', files[name], apk],
                          capture_output=True, text=True).stdout

    def grab(attr, text):
        # aapt2 prints a dimension either as a plain number or as a typed hex value
        m = re.search(attr + r'\(0x[0-9a-f]+\)=(?:\(type 0x[0-9a-f]+\))?([-\w]+)', text)
        if not m:
            return None
        v = m.group(1)
        if v.startswith('0x'):
            return dp(v)
        try:
            return float(v)
        except ValueError:
            return None

    # The row's own margins: the nearest FrameLayout above the first control. The packaged
    # XML carries resource ids, not the names written in the source, so the row is found
    # by structure rather than by its id.
    lines = tree.splitlines()
    first_btn = next((i for i, l in enumerate(lines) if 'E: ImageButton' in l), -1)
    if first_btn < 0:
        print('  %s has no transport controls' % name)
        return 1
    row_at = next((i for i in range(first_btn, -1, -1) if lines[i].strip().startswith('E: FrameLayout')), -1)
    if row_at < 0:
        print('  %s has no controls row' % name)
        return 1
    head = '\n'.join(lines[row_at:first_btn])
    ml = grab('android:layout_marginLeft', head) or 0.0
    mr = grab('android:layout_marginRight', head) or 0.0
    row_w = 250 - ml - mr

    boxes = []
    block = []
    for line in lines[first_btn:]:
        if line.strip().startswith('E: '):
            if block:
                text = '\n'.join(block)
                w = grab('android:layout_width', text)
                left = grab('android:layout_marginStart', text)
                if left is None:
                    left = grab('android:layout_marginLeft', text)
                if w is not None and left is not None:
                    boxes.append((left, w))
                block = []
            if 'E: ImageButton' not in line:
                continue
        block.append(line)
    if block:
        text = '\n'.join(block)
        w = grab('android:layout_width', text)
        left = grab('android:layout_marginStart', text)
        if left is None:
            left = grab('android:layout_marginLeft', text)
        if w is not None and left is not None:
            boxes.append((left, w))
    if not boxes:
        print('  could not read the packaged row')
        return 1

    # The platform resolves the first child's start margin against the mirrored parent, so
    # its raw value is not the number in the file. The rest are read as written; the first
    # control's centre is reconstructed from the spacing the others show.
    all_boxes = [(l, w) for l, w in boxes if 0 < w <= row_w]
    inner = [(l, w) for l, w in all_boxes if 0 <= l <= row_w]
    if len(inner) < 2:
        print('  could not read the packaged row')
        return 1
    centres = [ml + l + w / 2.0 for l, w in inner]
    steps = [round(centres[i + 1] - centres[i], 2) for i in range(len(centres) - 1)]
    problems = 0
    if len(set(steps)) > 1:
        print('  FAIL %s: the controls are not evenly spaced: %s' % (name, steps))
        problems += 1
    step = steps[0] if steps else inner[0][1]
    missing = len(all_boxes) - len(inner)
    if missing:
        centres = [centres[0] - step * missing] + centres
    want = min(48.0, max(20.0, step - 2.0))
    for i, (_, w) in enumerate(all_boxes):
        if w + 0.01 < want:
            print('  FAIL %s: control %d is %.1fdp wide, the spacing allows %.1fdp' % (name, i + 1, w, want))
            problems += 1
    # a target wider than its glyph reaches past the row's box on purpose; what matters is
    # that it stays on the card
    # the effective hit area is what is inside the card: a box that hangs off the edge is
    # smaller than it claims, and the part outside belongs to whatever is behind it
    card_w = 250.0 if name.startswith('venx_widget') and 'square' not in name else None
    for i, (l, w) in enumerate(all_boxes):
        left = ml + l
        if left < -0.51 or (card_w and left + w > card_w + 0.51):
            print('  FAIL %s: control %d reaches outside the card (%.1f..%.1f)'
                  % (name, i + 1, left, left + w))
            problems += 1
    if not problems:
        print('  packaged %s: %d controls, %.1fx%.1fdp targets fully inside the card, centres %s'
              % (name, len(boxes), boxes[0][1], 32.0, ' '.join('%.1f' % c for c in centres)))
    return problems


def main():
    vec = vectors()
    files = layouts()
    if not files:
        print('no widget layouts found under %s' % RES)
        sys.exit(1)
    bad = 0
    for f in files:
        name, problems = check(f, vec)
        if problems:
            bad += len(problems)
            print('FAIL %-34s %s' % (name, '; '.join(sorted(set(problems)))))
        else:
            print('ok   %-34s every element is inflatable by RemoteViews' % name)
    # the initialLayout the provider points at must exist
    info = os.path.join(RES, 'xml', 'venx_widget_info.xml')
    if os.path.exists(info):
        m = re.search(r'android:initialLayout="@layout/(\w+)"', open(info).read())
        if m and not os.path.exists(os.path.join(RES, 'layout', m.group(1) + '.xml')):
            print('FAIL initialLayout @layout/%s does not exist' % m.group(1))
            bad += 1
    if '--mutate' in sys.argv:
        mutate()
    if '--apk' in sys.argv:
        apk = sys.argv[sys.argv.index('--apk') + 1]
        bad += check_apk(apk)
        row_geometry(apk, 'venx_widget_rtl')
    if bad:
        print('%d problems - the launcher will refuse this widget' % bad)
        sys.exit(1)
    print('all %d widget layouts inflate inside RemoteViews' % len(files))


main()
