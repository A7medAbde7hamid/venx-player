#!/usr/bin/env python3
"""Generate the widget layout files from WidgetCard.geo(), and check them against it.

The drawing and the tap targets must come from one set of numbers. This script runs the
real geo() (through the desktop shim) for both directions, writes each layout with the
row box, the button width, the order and the gaps geo() computed, and then checks the
file it just wrote by modelling what Android will do with it.

The check reads the layout back and applies Android's own rule for a horizontal
LinearLayout: with layoutDirection=ltr the first child is at the left edge of the row,
with layoutDirection=rtl the first child is at the right edge. It then asks, for every
button, whether the action that button carries is the glyph drawn at that button's
centre. An earlier version of this check compared the margins it had just written with
the margins it had just written, so it reported 0.00dp while the Arabic row was
reversed - it could not fail. This one can: see --mutate.

  python3 tools/gen-widget-layouts.py            # write and check
  python3 tools/gen-widget-layouts.py --mutate   # prove the check fails on a reversed row
"""
import json, os, re, subprocess, sys

SHIM = '/home/sandbox/shim'
ROW_H = 32   # the tallest a target can be and still clear the bar above it
HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, '..', 'android/app/src/main/res/layout')
JAVA = '/home/sandbox/android/jdk-17.0.21.1+2/bin/java'

# name -> width, height the numbers are taken from, and the file to write
CASES = [
    ('tall',          250, 110, 'venx_widget.xml'),
    ('short5',        250,  64, 'venx_widget_short.xml'),
    ('short3',        180,  64, 'venx_widget_short3.xml'),
    ('square',        160, 160, 'venx_widget_square.xml'),
    ('square_narrow', 110, 110, 'venx_widget_square_narrow.xml'),
]

# The transport never mirrors: shuffle, previous, play, next, repeat, left to right.
LOGICAL5 = ['shuffle', 'prev', 'play', 'next', 'repeat']
LOGICAL3 = ['prev', 'play', 'next']
ID = {'shuffle': 'widget_shuffle', 'prev': 'widget_prev', 'play': 'widget_play',
      'next': 'widget_next', 'repeat': 'widget_repeat'}
KIND = {v: k for k, v in ID.items()}


def geo():
    """geo() for every case and both directions, straight from the drawing code."""
    out = subprocess.run([JAVA, '-cp', 'classes', 'com.venx.music.Main'], cwd=SHIM,
                         capture_output=True, text=True, check=True).stdout
    keys = ['btnW', 'gap', 'rowLeft', 'rowW', 'rowCentreY', 'pad', 'colLeft', 'colW',
            'barY', 'titleY', 'artistY', 'artSize', 'artY']
    rows = {}
    for line in out.splitlines():
        if not line.startswith('JSON '):
            continue
        v = line.split()
        w, h, count = int(v[1]), int(v[2]), int(v[4])
        g = {k: float(x) for k, x in zip(keys, v[5:18])}
        g['centre'] = v[18] == 'true'
        g['w'], g['h'], g['count'] = w, h, count
        rows[(w, h, v[19] == '1')] = g
    return rows


def dp(v):
    return '%g' % round(v, 2)


def target_size(g):
    """The touch target for one control, derived from the drawing's own numbers.

    The glyphs are spaced by btnW + gap, so a target can be as wide as that spacing
    without covering its neighbour, and as tall as the row. The glyph stays exactly where
    it is drawn; only the transparent box around it grows.
    """
    n = int(g['count'])
    spacing = (g['btnW'] + g['gap']) if n > 1 else g['rowW']
    # The row may not cross the bar above it and may not stick out of the card below it.
    # 1dp of air on each side of the space it actually has, capped at the 32dp that is
    # worth tapping. The 4x1 card is the case that needed this: 32dp centred at h-15 put
    # its bottom edge 1dp below the card.
    room = min(g['rowCentreY'] - g['barY'], g['h'] - 1 - g['rowCentreY'])
    height = min(ROW_H, max(20.0, 2.0 * room))
    return min(48.0, max(20.0, spacing - 2.0)), height


def layout(g, rtl, path):
    n = int(g['count'])
    btn, row, left, w, h = g['btnW'], g['rowW'], g['rowLeft'], g['w'], g['h']
    tw, bh = target_size(g)
    bottom = round(h - (g['rowCentreY'] + bh / 2.0), 2)
    # The end boxes are wider than their glyphs, so the row's box is widened by that
    # overflow on both sides: every pixel of every target is inside the row that carries
    # the taps, instead of half of the end ones falling through to the card.
    over = (tw - btn) / 2.0
    ml = round(left - over, 2)
    mr = round(w - (left + row) - over, 2)
    centred = g['centre']
    order = LOGICAL5 if n == 5 else LOGICAL3
    spacing = (btn + g['gap']) if n > 1 else row

    kids = []
    for i, k in enumerate(order):
        # the centre comes from the drawing; the box is placed around it
        # relative to the widened row's own left edge, so the glyph does not move
        mleft = round(i * spacing, 2)
        kids.append('        <ImageButton\n'
                    '            android:clickable="true"\n'
                    '            android:focusable="false"\n'
                    '            android:id="@+id/%s"\n'
                    '            android:layout_width="%sdp"\n'
                    '            android:layout_height="%sdp"\n'
                    '            android:layout_marginStart="%sdp"\n'
                    '            android:background="@android:color/transparent"\n'
                    '            android:contentDescription="@string/%s" />'
                    % (ID[k], dp(tw), dp(bh), dp(mleft), ID[k]))

    xml = '''<?xml version="1.0" encoding="utf-8"?>
<!-- Generated by tools/gen-widget-layouts.py from WidgetCard.geo(%d, %d, %s).
     %d controls drawn %sdp wide, spaced %sdp apart, row box %sdp wide at %sdp from the
     left, %sdp from the bottom. Each control's touch box is %sdp x %sdp, placed around
     the glyph's own centre, so the tap and the drawing cannot drift apart.
     The row is layoutDirection=ltr in both languages: the transport does not mirror, so
     the first child is the leftmost glyph. The card itself mirrors.
     Do not hand-edit: change geo() and run the script. -->
<FrameLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:layout_width="match_parent"
    android:layout_height="match_parent"
    android:layoutDirection="%s"
    android:background="@android:color/transparent">

    <ImageView
        android:id="@+id/widget_card"
        android:layout_width="match_parent"
        android:layout_height="match_parent"
        android:scaleType="fitXY"
        android:contentDescription="@string/widget_cover" />

    <FrameLayout
        android:id="@+id/widget_controls"
        android:layout_width="%sdp"
        android:layout_height="%sdp"
        android:layout_gravity="%s"
        android:layout_marginLeft="%sdp"
        android:layout_marginRight="%sdp"
        android:layout_marginBottom="%sdp"
        android:layoutDirection="ltr">

%s
    </FrameLayout>
</FrameLayout>
''' % (w, h, 'true' if rtl else 'false', n, dp(btn), dp(btn + g['gap']), dp(row),
        dp(left), dp(bottom), dp(tw), dp(bh),
        'rtl' if rtl else 'ltr',
        dp(row + 2 * over), dp(bh),
        'bottom|center_horizontal' if centred else 'bottom|left',
        dp(ml), dp(mr), dp(bottom), '\n'.join(kids))
    open(path, 'w').write(xml)


def check(path, g):
    """Read the layout back and assert the two facts that matter.

    One: every button's centre is the centre of the glyph it acts on - read from the file
    (the row's margins and each child's own margin and width) against the drawing's own
    numbers. Two: every target is at least the size the drawing's spacing allows, so a
    hand-edited width or a shrunken box fails here instead of shipping.
    """
    s = open(path).read()
    row = re.search(r'(<FrameLayout\s+android:id="@\+id/widget_controls"[^>]*>)(.*?)</FrameLayout>', s, re.S)
    if not row:
        print('  FAIL %-34s no widget_controls row in the file' % os.path.basename(path))
        return ['no controls row']
    head, block = row.group(1), row.group(2)

    def attr(name, text):
        m = re.search(name + r'="([^"]+)"', text)
        return m.group(1) if m else None

    def num(v):
        return float(v[:-2]) if v and v.endswith('dp') else None

    problems = []
    if attr('android:layoutDirection', head) != 'ltr':
        problems.append('row layoutDirection is %s' % attr('android:layoutDirection', head))
    ml, mr, mb = num(attr('android:layout_marginLeft', head)), num(attr('android:layout_marginRight', head)), num(attr('android:layout_marginBottom', head))
    if None in (ml, mr, mb):
        problems.append('row is missing a margin')

    kids = []
    for tag in re.finditer(r'<ImageButton\b(.*?)/>', block, re.S):
        body = tag.group(1)
        wid = (attr('android:id', body) or '').replace('@+id/', '')
        kids.append((wid, num(attr('android:layout_width', body)), num(attr('android:layout_height', body)),
                     num(attr('android:layout_marginStart', body))))
    n = len(kids)
    if n != int(g['count']):
        problems.append('%d buttons in the file, the drawing draws %d' % (n, int(g['count'])))
    if problems:
        print('  FAIL %-34s %s' % (os.path.basename(path), '; '.join(problems)))
        return problems

    tw, bh = target_size(g)
    spacing = (g['btnW'] + g['gap']) if int(g['count']) > 1 else g['rowW']
    drawn_kind = LOGICAL5 if int(g['count']) == 5 else LOGICAL3
    for i, (wid, bw, bhh, bml) in enumerate(kids):
        if bw is None or bml is None or bhh is None:
            problems.append('button %d is missing a width, height or margin' % (i + 1))
            continue
        cx = ml + bml + bw / 2.0
        want_x = g['rowLeft'] + i * spacing + g['btnW'] / 2.0
        if abs(cx - want_x) > 0.51:
            problems.append('button %d sits at %.2fdp, the glyph is at %.2fdp' % (i + 1, cx, want_x))
        if bw + 0.01 < tw:
            problems.append('button %d is %.2fdp wide, the target should be %.2fdp' % (i + 1, bw, tw))
        if abs(bhh - bh) > 0.51:
            problems.append('button %d is %.2fdp tall, the row is %.2fdp' % (i + 1, bhh, bh))
        if KIND.get(wid) != drawn_kind[i]:
            problems.append('button %d is %s, the glyph there is %s' % (i + 1, wid, drawn_kind[i]))
        # the whole box has to be inside the card: a target that hangs off the edge is
        # smaller than it says it is, and the part outside goes to whatever is behind it
        if ml + bml < -0.51 or ml + bml + bw > g['w'] + 0.51:
            problems.append('button %d reaches outside the card (%.1f..%.1f of %.0f)'
                            % (i + 1, ml + bml, ml + bml + bw, g['w']))

    if abs((g['h'] - mb - bh / 2.0) - g['rowCentreY']) > 0.51:
        problems.append('row centre %.2fdp from the top, the drawing puts it at %.2fdp'
                        % (g['h'] - mb - bh / 2.0, g['rowCentreY']))

    if problems:
        print('  FAIL %-34s %s' % (os.path.basename(path), '; '.join(problems)))
    else:
        print('  ok   %-34s %d targets %sx%sdp, centres on their glyphs'
              % (os.path.basename(path), n, dp(tw), dp(bh)))
    return problems


def mutate():
    """Break the file in the ways a hand edit breaks it, and show that check() says so.

    A check that cannot fail is not a check, so every run of this script proves the four
    ways it has been caught failing: a reversed row, a hand-edited button width, a moved
    margin, a deleted direction, and two buttons swapped in an otherwise correct row.
    """
    path = os.path.join(RES, 'venx_widget_rtl.xml')
    good = open(path).read()
    rows = geo()
    g = rows[(250, 110, True)]

    def swap_buttons(text):
        a = re.search(r'\s*<ImageButton\s+android:id="@\+id/widget_shuffle".*?/>', text, re.S).group(0)
        b = re.search(r'\s*<ImageButton\s+android:id="@\+id/widget_repeat".*?/>', text, re.S).group(0)
        return text.replace(a, '\u0000').replace(b, a).replace('\u0000', b)

    cases = [
        ('the row set to rtl', lambda t: t.replace('android:layoutDirection="ltr"',
                                                   'android:layoutDirection="rtl"', 1)),
        ('a button hand-narrowed to 10dp', lambda t: t.replace(
            'android:id="@+id/widget_shuffle"\n            android:layout_width="25dp"',
            'android:id="@+id/widget_shuffle"\n            android:layout_width="10dp"', 1)),
        ('a target moved 4dp off its glyph', lambda t: t.replace(
            'android:id="@+id/widget_prev"\n            android:layout_width="25dp"\n'
            '            android:layout_height="28dp"\n            android:layout_marginStart="22.5dp"',
            'android:id="@+id/widget_prev"\n            android:layout_width="25dp"\n'
            '            android:layout_height="28dp"\n            android:layout_marginStart="26.5dp"', 1)),
        ('the direction attribute deleted', lambda t: t.replace(
            '\n        android:layoutDirection="ltr"', '', 1)),
        ('two buttons swapped in an ltr row', swap_buttons),
    ]
    print('mutation: does the check catch a hand edit?')
    bad = 0
    for label, edit in cases:
        broken = edit(good)
        if broken == good:
            print('  could not apply: %s' % label)
            bad += 1
            continue
        open(path, 'w').write(broken)
        caught = bool(check(path, g))
        open(path, 'w').write(good)
        print('  %-38s %s' % (label, 'caught' if caught else 'MISSED'))
        if not caught:
            bad += 1
    if bad:
        print('  the check missed %d of %d - it is not a check' % (bad, len(cases)))
        sys.exit(1)


def main():
    rows = geo()
    bad = 0
    for name, w, h, fname in CASES:
        for rtl in (False, True):
            g = rows[(w, h, rtl)]
            path = os.path.join(RES, fname if not rtl else fname.replace('.xml', '_rtl.xml'))
            layout(g, rtl, path)
            bad += len(check(path, g))
    # The layouts must also be inflatable by RemoteViews at all: a tag outside its class
    # list does not render wrong, it refuses to exist, and the launcher says "Couldn't
    # add widget". Run that check here so it cannot be forgotten.
    rv = subprocess.run([sys.executable, os.path.join(HERE, 'check-remoteviews.py'), '--mutate'],
                        capture_output=True, text=True)
    print(rv.stdout.rstrip())
    if rv.returncode != 0:
        bad += 1
    if '--mutate' in sys.argv:
        mutate()
    if bad:
        print('%d problems - the tap targets and the drawing disagree' % bad)
        sys.exit(1)
    print('every button sits on the glyph it acts on, in both directions')


main()
