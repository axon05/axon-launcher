"""Axon design kit: tokens, text as paths (Google Sans Flex), Material 3 Expressive shapes, Material Symbols."""
import io, math, os, re, functools
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
import uharfbuzz as hb

HERE = os.path.dirname(os.path.abspath(__file__))
FONT = os.path.join(HERE, '..', '..', 'android', 'app', 'src', 'main', 'res', 'font', 'google_sans_flex.ttf')
ICONS = os.path.join(HERE, 'icons')   # Material Symbols Rounded, 24 px (Apache License 2.0)


# Colour tokens: the app's default scheme (cyan seed #00B4D8), see android/.../ui/Theme.kt.
DARK = dict(
    primary='#5AD5F9', onPrimary='#003544', primaryContainer='#004E61', onPrimaryContainer='#B8EAFF',
    secondary='#B3CAD4', secondaryContainer='#354A52', onSecondaryContainer='#CFE6F1',
    tertiary='#C4C3EA', tertiaryContainer='#444465', onTertiaryContainer='#E2DFFF',
    surface='#0F1416', onSurface='#DEE3E6', onSurfaceVariant='#BFC8CC', outline='#899296', outlineVariant='#3F484C',
    lowest='#0A0F11', low='#171C1E', container='#1B2022', high='#252B2D', highest='#303638',
    error='#FFB4AB', errorContainer='#93000A', onErrorContainer='#FFDAD6',
)
LIGHT = dict(
    primary='#00677F', onPrimary='#FFFFFF', primaryContainer='#B8EAFF', onPrimaryContainer='#001F28',
    secondary='#4C626A', secondaryContainer='#CFE6F1', onSecondaryContainer='#071E25',
    tertiary='#5B5B7D', tertiaryContainer='#E2DFFF', onTertiaryContainer='#181836',
    surface='#F5FAFD', onSurface='#171C1E', onSurfaceVariant='#3F484C', outline='#6F797C', outlineVariant='#BFC8CC',
    lowest='#FFFFFF', low='#EFF4F7', container='#E9EFF1', high='#E3E9EC', highest='#DEE3E6',
    error='#BA1A1A', errorContainer='#FFDAD6', onErrorContainer='#410002',
)


@functools.lru_cache(None)
def _instance(wght, opsz, rond, wdth):
    f = TTFont(FONT)
    inst = instancer.instantiateVariableFont(f, {'wght': wght, 'opsz': opsz, 'ROND': rond, 'wdth': wdth, 'slnt': 0})
    buf = io.BytesIO(); inst.save(buf); data = buf.getvalue()
    tt = TTFont(io.BytesIO(data))
    return tt, hb.Font(hb.Face(data)), tt['head'].unitsPerEm


def text(s, x, y, size, wght=400, fill='#000', anchor='start', rond=0, wdth=100, ls=0.0, opsz=None):
    """A line of text as one <path>. y is the baseline. ls: letter spacing in em."""
    tt, font, upm = _instance(wght, opsz if opsz is not None else max(8, min(144, size * 0.75)), rond, wdth)
    buf = hb.Buffer(); buf.add_str(s); buf.guess_segment_properties()
    hb.shape(font, buf, {'kern': True, 'liga': True})
    gs = tt.getGlyphSet(); order = tt.getGlyphOrder()
    k = size / upm
    total = sum(p.x_advance for p in buf.glyph_positions) * k + ls * size * max(0, len(buf.glyph_infos) - 1)
    ox = x - (total if anchor == 'end' else total / 2 if anchor == 'middle' else 0)
    pen = SVGPathPen(gs)
    cx = 0.0
    for info, pos in zip(buf.glyph_infos, buf.glyph_positions):
        name = order[info.codepoint]
        tp = TransformPen(pen, (k, 0, 0, -k, ox + (cx + pos.x_offset) * k, y - pos.y_offset * k))
        gs[name].draw(tp)
        cx += pos.x_advance + ls * upm
    d = pen.getCommands()
    return f'<path fill="{fill}" d="{_round(d)}"/>', total


def width(s, size, wght=400, rond=0, wdth=100, ls=0.0):
    return text(s, 0, 0, size, wght, '#000', rond=rond, wdth=wdth, ls=ls)[1]


def _round(d):
    return re.sub(r'-?\d+\.\d+', lambda m: f'{float(m.group()):.1f}'.rstrip('0').rstrip('.'), d)


def shape(kind, cx, cy, r, fill, rot=0.0, extra=''):
    """Material 3 Expressive shapes as smooth closed paths: cookie (9 soft scallops, MaterialShapes.Cookie9Sided),
    sunny (8 soft points), clover (4 leaves), circle, pill is separate."""
    if kind == 'circle':
        return f'<circle cx="{cx:.1f}" cy="{cy:.1f}" r="{r:.1f}" fill="{fill}" {extra}/>'
    n, a = {'cookie': (9, 0.085), 'sunny': (8, 0.06), 'clover': (4, 0.2), 'cookie4': (4, 0.1), 'cookie12': (12, 0.06)}[kind]
    pts = []
    steps = 240
    for i in range(steps):
        t = 2 * math.pi * i / steps
        rr = r * (1 - a + a * math.cos(n * (t + rot)))
        pts.append((cx + rr * math.cos(t), cy + rr * math.sin(t)))
    d = 'M' + ' L'.join(f'{px:.1f},{py:.1f}' for px, py in pts) + 'Z'
    return f'<path fill="{fill}" d="{d}" {extra}/>'


def icon(name, x, y, size, fill):
    """A Material Symbols Rounded icon (24 px grid, viewBox 0 -960 960 960) with its top left at x, y."""
    svg = open(f'{ICONS}/{name}.svg').read()
    d = re.search(r' d="([^"]+)"', svg).group(1)
    s = size / 960
    return f'<path fill="{fill}" transform="translate({x:.1f} {y + size:.1f}) scale({s:.5f})" d="{d}"/>'


def rrect(x, y, w, h, r, fill, extra=''):
    return f'<rect x="{x:.1f}" y="{y:.1f}" width="{w:.1f}" height="{h:.1f}" rx="{r:.1f}" fill="{fill}" {extra}/>'


def svg(w, h, body, label):
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{w}" height="{h}" viewBox="0 0 {w} {h}" role="img" '
            f'aria-label="{label}">\n<title>{label}</title>\n' + '\n'.join(body) + '\n</svg>\n')

