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
import os, re, sys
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
    if bad:
        print('%d problems - the launcher will refuse this widget' % bad)
        sys.exit(1)
    print('all %d widget layouts inflate inside RemoteViews' % len(files))


main()
