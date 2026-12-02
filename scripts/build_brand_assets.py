"""Builds Anthias-Android's brand assets from Screenly/Anthias's vector logo sources.

    uv run --with resvg-py --with pillow scripts/build_brand_assets.py <Screenly/Anthias checkout> . <preview dir>

The launcher icon layers and the notification icon become VectorDrawables (paths and linear
gradients, kept under lint's 800-character VectorPath limit); the TV banner and the full logo are
rendered with resvg. The preview dir gets PNG previews, rendered back from the generated files.
"""
import io
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

import resvg_py
from PIL import Image

SVG_NS = '{http://www.w3.org/2000/svg}'
PLUM = '#270035'        # Anthias --color-plum-800, the wordmark colour on light backgrounds
CANVAS_DEEP = '#0F0019'  # Anthias --color-canvas-deep, its splash background

ANTHIAS, ANDROID, PREVIEW = (Path(a) for a in sys.argv[1:4])
RES = ANDROID / 'app/src/main/res'
MARK_SVG = ANTHIAS / 'website/assets/images/logo.svg'               # the mark, 50x48
FULL_WHITE_SVG = ANTHIAS / 'src/anthias_server/app/static/img/logo-full-splash.svg'  # white wordmark
FULL_DARK_SVG = ANTHIAS / 'src/anthias_webview/res/anthias-logo.svg'  # plum wordmark
FAVICONS = ANTHIAS / 'src/anthias_server/app/static/favicons'


# ---- SVG reading ------------------------------------------------------------------------------

def read_svg(path):
    root = ET.parse(path).getroot()
    vb = [float(v) for v in root.get('viewBox').split()]
    grads = {}
    for g in root.iter(SVG_NS + 'linearGradient'):
        assert g.get('gradientUnits') == 'userSpaceOnUse', path
        stops = []
        for s in g.iter(SVG_NS + 'stop'):
            stops.append((float(s.get('offset', '0')), s.get('stop-color')))
        grads[g.get('id')] = {k: float(g.get(k)) for k in ('x1', 'y1', 'x2', 'y2')} | {'stops': stops}
    paths = []
    for p in root.iter(SVG_NS + 'path'):
        fill = p.get('fill')
        m = re.fullmatch(r'url\(#(.+)\)', fill or '')
        paths.append({'d': p.get('d'), 'fill': grads[m.group(1)] if m else fill})
    return vb[2], vb[3], paths


NUM = re.compile(r'-?\d*\.?\d+(?:e-?\d+)?')
MAX_PATH = 790  # lint's VectorPath limit is 800 characters


TOKEN = re.compile(r'[A-Za-z]|-?\d*\.?\d+(?:e-?\d+)?')


def rounded(d, places=2):
    """[d] at 2 decimals, in the shortest form SVG path syntax allows (no leading zeros, no
    separator before a minus sign or after a number that already has a decimal point)."""
    out, prev = [], ''
    for t in TOKEN.findall(d):
        if t.isalpha():
            out.append(t)
            prev = t
            continue
        n = fmt(round(float(t), places))
        n = n.replace('-0.', '-.') if n.startswith('-0.') else (n[1:] if n.startswith('0.') else n)
        if n == '-0':
            n = '0'
        if prev and not prev.isalpha() and not n.startswith('-') and not (n.startswith('.') and '.' in prev):
            out.append(' ')
        out.append(n)
        prev = n
    return ''.join(out)


def bbox(sub):
    nums = [float(n) for n in NUM.findall(sub)]
    xs, ys = nums[0::2], nums[1::2]
    return min(xs), min(ys), max(xs), max(ys)


def split(d):
    """A long path as several, one per outer contour with the contours inside it (a letter and
    its counters), so each stays short and nonzero filling still leaves the holes."""
    if len(rounded(d)) <= MAX_PATH:
        return [rounded(d)]
    subs = ['M' + s for s in rounded(d).split('M') if s.strip()]
    assert all('m' not in s for s in subs), 'relative moveto'
    boxes = [bbox(s) for s in subs]

    def inside(a, b):
        return a != b and b[0] <= a[0] and b[1] <= a[1] and a[2] <= b[2] and a[3] <= b[3]

    groups = {}
    for i, b in enumerate(boxes):
        outer = [j for j, o in enumerate(boxes) if inside(b, o)]
        root = max(outer, key=lambda j: (boxes[j][2] - boxes[j][0]) * (boxes[j][3] - boxes[j][1])) if outer else i
        groups.setdefault(root, []).append(subs[i])
    out = [''.join(g) for g in groups.values()]
    # A single contour (with its holes) still too long: a decimal less, at most 0.05 units off.
    out = [o if len(o) <= MAX_PATH else rounded(o, 1) for o in out]
    assert all(len(o) <= MAX_PATH for o in out), max(len(o) for o in out)
    return out


def color(c):
    named = {'white': '#FFFFFF', 'black': '#000000'}
    c = named.get(c, c).upper()
    assert re.fullmatch(r'#[0-9A-F]{6}', c), c
    return c


# ---- VectorDrawable writing -------------------------------------------------------------------

def vector(paths, viewport, size_dp, transform=None, solid=None, tint=None):
    """A VectorDrawable of [paths] in a [viewport] (w, h), [size_dp] (w, h), optionally moved by
    [transform] (scale, tx, ty) and all filled with [solid]."""
    vw, vh = viewport
    out = ['<?xml version="1.0" encoding="utf-8"?>',
           '<!-- Generated from Screenly/Anthias\'s logo sources by scripts/build_brand_assets.py; edit those, not this. -->',
           '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
           '    xmlns:aapt="http://schemas.android.com/aapt"',
           f'    android:width="{fmt(size_dp[0])}dp"',
           f'    android:height="{fmt(size_dp[1])}dp"',
           f'    android:viewportWidth="{fmt(vw)}"',
           f'    android:viewportHeight="{fmt(vh)}"' + (f'\n    android:tint="{tint}">' if tint else '>')]
    indent = '    '
    if transform:
        s, tx, ty = transform
        out.append(f'    <group android:scaleX="{fmt(s)}" android:scaleY="{fmt(s)}" '
                   f'android:translateX="{fmt(tx)}" android:translateY="{fmt(ty)}">')
        indent = '        '
    for p in [dict(p, d=piece) for p in paths for piece in split(p['d'])]:
        fill = p['fill']
        if fill in (None, 'none'):
            continue
        if solid:
            out.append(f'{indent}<path android:fillColor="{solid}" android:pathData="{p["d"]}" />')
        elif isinstance(fill, dict):
            out.append(f'{indent}<path android:pathData="{p["d"]}">')
            out.append(f'{indent}    <aapt:attr name="android:fillColor">')
            out.append(f'{indent}        <gradient android:type="linear" android:startX="{fmt(fill["x1"])}" '
                       f'android:startY="{fmt(fill["y1"])}" android:endX="{fmt(fill["x2"])}" android:endY="{fmt(fill["y2"])}">')
            for off, c in fill['stops']:
                out.append(f'{indent}            <item android:offset="{fmt(off)}" android:color="{color(c)}" />')
            out.append(f'{indent}        </gradient>')
            out.append(f'{indent}    </aapt:attr>')
            out.append(f'{indent}</path>')
        else:
            out.append(f'{indent}<path android:fillColor="{color(fill)}" android:pathData="{p["d"]}" />')
    if transform:
        out.append('    </group>')
    out.append('</vector>')
    return '\n'.join(out) + '\n'


def fmt(v):
    return f'{v:.4f}'.rstrip('0').rstrip('.')


# ---- SVG writing (for PNGs and previews) --------------------------------------------------------

def svg_group(paths, transform=None, solid=None, gid='g'):
    defs, body = [], []
    for i, p in enumerate(paths):
        fill = p['fill']
        if fill in (None, 'none'):
            continue
        if solid:
            f = solid
        elif isinstance(fill, dict):
            f = f'url(#{gid}{i})'
            stops = ''.join(f'<stop offset="{o}" stop-color="{c}"/>' for o, c in fill['stops'])
            defs.append(f'<linearGradient id="{gid}{i}" gradientUnits="userSpaceOnUse" x1="{fill["x1"]}" '
                        f'y1="{fill["y1"]}" x2="{fill["x2"]}" y2="{fill["y2"]}">{stops}</linearGradient>')
        else:
            f = color(fill)
        body.append(f'<path d="{p["d"]}" fill="{f}"/>')
    t = f' transform="translate({transform[1]} {transform[2]}) scale({transform[0]})"' if transform else ''
    return f'<defs>{"".join(defs)}</defs><g{t}>{"".join(body)}</g>'


def png(svg, w, h):
    data = resvg_py.svg_to_bytes(svg_string=svg, width=w, height=h)
    return Image.open(io.BytesIO(bytes(data))).convert('RGBA')


def fit(content_w, content_h, box_x, box_y, box_w, box_h):
    """scale and translation that centre a content_w x content_h drawing in the box."""
    s = min(box_w / content_w, box_h / content_h)
    return s, box_x + (box_w - content_w * s) / 2, box_y + (box_h - content_h * s) / 2


# ---- assets -----------------------------------------------------------------------------------

def main():
    mw, mh, mark = read_svg(MARK_SVG)
    fw, fh, full_white = read_svg(FULL_WHITE_SVG)
    _, _, _ = read_svg(FULL_DARK_SVG)  # README only, copied as is

    drawable = RES / 'drawable'
    drawable.mkdir(parents=True, exist_ok=True)

    # Adaptive icon layers: 108dp canvas, everything inside the 66dp safe zone (a 72dp circle is
    # what launchers show at most; the mark is kept within 60dp so no mask clips it).
    fg_t = fit(mw, mh, 24, 24, 60, 60)
    (drawable / 'ic_launcher_foreground.xml').write_text(vector(mark, (108, 108), (108, 108), fg_t))
    (drawable / 'ic_launcher_monochrome.xml').write_text(vector(mark, (108, 108), (108, 108), fg_t, solid='#FFFFFF'))

    # Notification: a white silhouette on a 24dp canvas, within its 20dp live area.
    (drawable / 'ic_stat_anthias.xml').write_text(
        vector(mark, (24, 24), (24, 24), fit(mw, mh, 2, 2, 20, 20), solid='#FFFFFF'))

    # The full logo with the white wordmark, as Anthias's viewer splash shows it. Rendered from
    # the SVG rather than a VectorDrawable: two of its letters are single outlines of ~1400
    # characters, and lint (VectorPath) wants paths under 800. The player shows it at most 64dp
    # tall, so 64dp at each density, up to xxxhdpi.
    for density, scale in {'xhdpi': 2, 'xxhdpi': 3, 'xxxhdpi': 4}.items():
        h = 64 * scale
        w = round(h * fw / fh)
        out = RES / f'drawable-{density}'
        out.mkdir(exist_ok=True)
        logo_svg = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {fw} {fh}">{svg_group(full_white)}</svg>')
        png(logo_svg, w, h).save(out / 'anthias_logo_full.png', optimize=True)

    mipmap_any = RES / 'mipmap-anydpi'  # minSdk 26: -v26 is implied (lint ObsoleteSdkInt)
    mipmap_any.mkdir(exist_ok=True)
    adaptive = ('<?xml version="1.0" encoding="utf-8"?>\n'
                '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
                '    <background android:drawable="@color/anthias_icon_background" />\n'
                '    <foreground android:drawable="@drawable/ic_launcher_foreground" />\n'
                '    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />\n'
                '</adaptive-icon>\n')
    for name in ('ic_launcher', 'ic_launcher_round'):
        (mipmap_any / f'{name}.xml').write_text(adaptive)

    # No legacy density PNGs: with minSdk 26 every device uses the adaptive icon, and lint
    # (IconXmlAndPng) rejects PNGs next to it.

    # Android TV banner: 320x180 px at xhdpi (Google's size), and the same 160x90dp above it.
    # Launchers show it as a small tile (about 198x112 in Google TV's Apps row), where the logo's
    # "BY SCREENLY" line (its last path) can't be read, so the banner leaves it out and lets the
    # mark and "Anthias" fill most of the tile.
    banner_logo = full_white[:-1]
    x0, y0, x1, y1 = drawn_box(banner_logo, fw, fh)
    for density, scale in {'xhdpi': 1, 'xxhdpi': 1.5, 'xxxhdpi': 2}.items():
        w, h = round(320 * scale), round(180 * scale)
        s_, tx, ty = fit(x1 - x0, y1 - y0, w * 0.08, h * 0.2, w * 0.84, h * 0.6)
        t = (s_, tx - x0 * s_, ty - y0 * s_)
        banner_svg = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {w} {h}"><rect width="{w}" '
                      f'height="{h}" fill="{PLUM}"/>{svg_group(banner_logo, t)}</svg>')
        d = RES / f'drawable-{density}'
        d.mkdir(exist_ok=True)
        png(banner_svg, w, h).convert('RGB').save(d / 'banner.png', optimize=True)

    # Web UI: Anthias's favicon set, as is.
    pub = ANDROID / 'frontend/public/favicons'
    pub.mkdir(parents=True, exist_ok=True)
    for f in FAVICONS.iterdir():
        if f.name != 'favicon.ico':  # served from the root, as browsers ask for it there
            (pub / f.name).write_bytes(f.read_bytes())

    # README: both wordmarks, for light and dark GitHub themes.
    docs = ANDROID / 'docs/images'
    docs.mkdir(parents=True, exist_ok=True)
    (docs / 'anthias-logo.svg').write_bytes(FULL_DARK_SVG.read_bytes())
    (docs / 'anthias-logo-dark-mode.svg').write_bytes(FULL_WHITE_SVG.read_bytes())

    previews(mark, fg_t, full_white, (fw, fh))


def drawn_box(paths, vw, vh, scale=8):
    """The extent of what [paths] actually draw, in viewport units (measured from a render)."""
    img = png(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {vw} {vh}">{svg_group(paths)}</svg>',
              int(vw * scale), int(vh * scale))
    l, t, r, b = img.getchannel('A').getbbox()
    return l / scale, t / scale, r / scale, b / scale


def rounded_mask(px, r):
    from PIL import ImageDraw
    m = Image.new('L', (px, px), 0)
    ImageDraw.Draw(m).rounded_rectangle((0, 0, px - 1, px - 1), radius=r, fill=255)
    return m


def circle_mask(px):
    from PIL import ImageDraw
    m = Image.new('L', (px, px), 0)
    ImageDraw.Draw(m).ellipse((0, 0, px - 1, px - 1), fill=255)
    return m


# ---- previews: rendered back from the generated VectorDrawables --------------------------------

def vd_to_svg(path, bg=None, size=None):
    """Renders a generated VectorDrawable by reading it back, so the preview shows the shipped XML."""
    a = '{http://schemas.android.com/apk/res/android}'
    root = ET.parse(path).getroot()
    vw, vh = float(root.get(a + 'viewportWidth')), float(root.get(a + 'viewportHeight'))
    group = root.find('group')
    t = ''
    if group is not None:
        t = (f' transform="translate({group.get(a + "translateX")} {group.get(a + "translateY")}) '
             f'scale({group.get(a + "scaleX")})"')
    defs, body = [], []
    for i, p in enumerate(root.iter('path')):
        fill = p.get(a + 'fillColor')
        if fill is None:
            g = p.find('.//gradient')
            stops = ''.join(f'<stop offset="{s.get(a + "offset")}" stop-color="{s.get(a + "color")}"/>'
                            for s in g.iter('item'))
            defs.append(f'<linearGradient id="p{i}" gradientUnits="userSpaceOnUse" x1="{g.get(a + "startX")}" '
                        f'y1="{g.get(a + "startY")}" x2="{g.get(a + "endX")}" y2="{g.get(a + "endY")}">{stops}</linearGradient>')
            fill = f'url(#p{i})'
        body.append(f'<path d="{p.get(a + "pathData")}" fill="{fill}"/>')
    rect = f'<rect width="{vw}" height="{vh}" fill="{bg}"/>' if bg else ''
    return (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {vw} {vh}">{rect}<defs>{"".join(defs)}</defs>'
            f'<g{t}>{"".join(body)}</g></svg>')


def previews(mark, fg_t, full_white, full_size):
    from PIL import ImageDraw
    PREVIEW.mkdir(parents=True, exist_ok=True)
    d = RES / 'drawable'
    # Launcher: the adaptive icon under a circle, squircle and rounded-square mask, plus themed.
    fg = png(vd_to_svg(d / 'ic_launcher_foreground.xml', bg=PLUM), 432, 432)
    mono = png(vd_to_svg(d / 'ic_launcher_monochrome.xml', bg='#1C1B33'), 432, 432)
    sheet = Image.new('RGB', (4 * 320 + 100, 380), '#F2F2F2')
    draw = ImageDraw.Draw(sheet)
    for i, (img, mask, label) in enumerate([
        (fg, circle_mask(288), 'circle mask'),
        (fg, rounded_mask(288, 288 * 0.3), 'squircle-ish mask'),
        (fg, rounded_mask(288, 288 * 0.12), 'rounded square'),
        (mono, circle_mask(288), 'themed (monochrome)'),
    ]):
        crop = img.crop((72, 72, 360, 360))
        sheet.paste(crop, (20 + i * 330, 20), mask)
        draw.text((20 + i * 330, 320), label, fill='#333333')
    sheet.save(PREVIEW / 'launcher-icon.png')
    # TV banner as shipped.
    banner = Image.open(RES / 'drawable-xxxhdpi/banner.png')
    banner.save(PREVIEW / 'tv-banner.png')
    banner.resize((198, 112), Image.LANCZOS).save(PREVIEW / 'tv-banner-tile-size.png')
    # Splash (Android 12+): the foreground at 240dp-equivalent on the splash background.
    splash = Image.new('RGB', (960, 540), CANVAS_DEEP)
    icon = png(vd_to_svg(d / 'ic_launcher_foreground.xml'), 288, 288)
    splash.paste(icon, (336, 126), icon)
    splash.save(PREVIEW / 'splash.png')
    # Idle screen: the full logo on Anthias's splash canvas.
    idle = Image.open(RES / 'drawable-xxxhdpi/anthias_logo_full.png').resize((534, 150), Image.LANCZOS)
    bg = png('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1920 1080"><defs>'
             '<radialGradient id="a" cx="0.2" cy="0.1" r="0.6"><stop offset="0" stop-color="rgb(124,48,205)" stop-opacity="0.45"/>'
             '<stop offset="1" stop-color="rgb(124,48,205)" stop-opacity="0"/></radialGradient>'
             '<radialGradient id="b" cx="0.85" cy="0.9" r="0.6"><stop offset="0" stop-color="rgb(91,32,144)" stop-opacity="0.4"/>'
             '<stop offset="1" stop-color="rgb(91,32,144)" stop-opacity="0"/></radialGradient>'
             f'<linearGradient id="c" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="{PLUM}"/>'
             f'<stop offset="1" stop-color="{CANVAS_DEEP}"/></linearGradient></defs>'
             '<rect width="1920" height="1080" fill="url(#c)"/><rect width="1920" height="1080" fill="url(#a)"/>'
             '<rect width="1920" height="1080" fill="url(#b)"/></svg>', 1920, 1080)
    bg.paste(idle, (693, 420), idle)
    bg.convert('RGB').save(PREVIEW / 'idle-logo.png')
    # Notification icon, white on a dark status bar.
    st = png(vd_to_svg(d / 'ic_stat_anthias.xml', bg='#202124'), 96, 96)
    st.save(PREVIEW / 'notification-icon.png')


if __name__ == '__main__':
    main()
