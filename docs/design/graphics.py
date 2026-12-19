"""Builds every design graphic of the repo, dark and light, from kit.py."""
import os, sys
sys.path.insert(0, os.path.dirname(__file__))
from kit import DARK, LIGHT, text, width, shape, icon, rrect, svg

ANIMATE = '--gif' in sys.argv   # also build the animated banner (takes a minute)
ARGS = [a for a in sys.argv[1:] if a != '--gif']
OUT = ARGS[0] if ARGS else os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'images')
os.makedirs(OUT, exist_ok=True)

# Fixed accents for dock icons, as on the TV.
DOCK = [('search', '#F6A35C'), ('shop', '#6DD58C'), ('person', '#7CACF8'), ('settings_remote', '#5AD5F9'),
        ('settings', None), ('dark_mode', None)]


def wavy(x0, x1, y, amp, wl, color, sw, phase=0.0):
    import math
    pts = []
    x = x0
    while x <= x1:
        pts.append(f'{x:.1f},{y + amp * math.sin(((x - x0) / wl - phase) * 2 * math.pi):.1f}')
        x += 2
    return f'<polyline points="{" ".join(pts)}" fill="none" stroke="{color}" stroke-width="{sw}" stroke-linecap="round" stroke-linejoin="round"/>'


def banner(c, mode, sel=0.0, phase=0.0, out=None):
    """sel: where the focus is on the row (0 = first tile, may be between tiles while it moves); phase: how far the
    player's wave has travelled, in wavelengths. The defaults give the still banner."""
    W, H = 1280, 640
    b = [f'<defs><clipPath id="card"><rect width="{W}" height="{H}" rx="40"/></clipPath>'
         f'<linearGradient id="frame" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="{c["primary"]}"/><stop offset="1" stop-color="{c["tertiary"]}"/></linearGradient>'
         f'<linearGradient id="t1" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="{c["primary"]}"/><stop offset="1" stop-color="{c["primaryContainer"]}"/></linearGradient>'
         f'<linearGradient id="t2" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="{c["tertiary"]}"/><stop offset="1" stop-color="{c["tertiaryContainer"]}"/></linearGradient>'
         f'<linearGradient id="t3" x1="0" y1="1" x2="1" y2="0"><stop offset="0" stop-color="{c["secondaryContainer"]}"/><stop offset="1" stop-color="{c["highest"]}"/></linearGradient>'
         '</defs>',
         '<g clip-path="url(#card)">', rrect(0, 0, W, H, 0, c['surface']),
         shape('cookie', 1215, 40, 190, c['primaryContainer'], rot=0.2, extra='opacity="0.9"'),
         shape('sunny', 40, 655, 170, c['tertiaryContainer'], extra='opacity="0.9"')]
    # Left: the name and what it is.
    p, w = text('Android TV · Google TV', 0, 0, 18, 500, c['onSecondaryContainer'])
    b.append(rrect(72, 118, w + 40, 40, 20, c['secondaryContainer']))
    b.append(text('Android TV · Google TV', 92, 145, 18, 500, c['onSecondaryContainer'])[0])
    b.append(text('Axon', 66, 268, 112, 700, c['onSurface'], rond=60, opsz=144)[0])
    b.append(text('Launcher', 66, 384, 112, 700, c['primary'], rond=60, opsz=144)[0])
    for i, line in enumerate(['A calm home screen for your TV:', 'big tiles, one search for every service,',
                              'Material 3 Expressive, made for the remote.']):
        b.append(text(line, 72, 446 + i * 36, 25, 400, c['onSurfaceVariant'])[0])
    # Right: the home screen on a TV.
    tx, ty, tw, th = 640, 110, 580, 404
    b.append(f'<clipPath id="tv"><rect x="{tx}" y="{ty}" width="{tw}" height="{th}" rx="32"/></clipPath>')
    b.append(rrect(tx, ty, tw, th, 32, c['lowest']))
    b.append('<g clip-path="url(#tv)">')
    # Top bar: profile, player, clock.
    b.append(shape('circle', tx + 44, ty + 50, 17, c['primaryContainer']))
    b.append(text('A', tx + 44, ty + 57, 18, 600, c['onPrimaryContainer'], anchor='middle')[0])
    px, pw = tx + 160, 260
    b.append(rrect(px, ty + 24, pw, 54, 27, c['high']))
    b.append(rrect(px + 8, ty + 31, 40, 40, 12, c['highest']))
    b.append(icon('music_note', px + 16, ty + 39, 24, c['onSurfaceVariant']))
    b.append(text('Lorem Ipsum', px + 58, ty + 47, 15, 600, c['onSurface'])[0])
    b.append(wavy(px + 58, px + 110, ty + 63, 2.5, 11, c['primary'], 3, phase))
    b.append(f'<line x1="{px + 117}" y1="{ty + 63}" x2="{px + 206}" y2="{ty + 63}" stroke="{c["secondaryContainer"]}" stroke-width="3" stroke-linecap="round"/>')
    b.append(shape('circle', px + pw - 27, ty + 51, 19, c['primaryContainer']))
    b.append(icon('pause', px + pw - 39, ty + 39, 24, c['onPrimaryContainer']))
    b.append(text('4:20', tx + tw - 28, ty + 58, 22, 500, c['onSurface'], anchor='end')[0])
    # The row: the selected tile with its name above it, lifted a little, in the focus frame.
    rx, ry, ts, gap = tx + 36, ty + 150, 116, 16
    names = ['Music', 'Movies', 'Live TV', 'Photos', 'Podcasts']
    tiles = [('url(#t1)', 'music_note'), ('url(#t2)', 'movie'), ('url(#t3)', 'live_tv'), (c['highest'], 'photo_library'), (c['high'], 'podcasts')]
    focus = int(round(sel))
    b.append(text(names[focus], rx + sel * (ts + gap) - 4, ry - 34, 20, 600, c['primary'])[0])
    for i, (fill, ic) in enumerate(tiles):
        lift = max(0.0, 1 - abs(sel - i))           # 1 on the focused tile, fading out while the focus moves on
        k = ts * (1 + 0.07 * lift)
        x = rx + i * (ts + gap) - (k - ts) / 2
        y = ry - (k - ts) / 2 - 6 * lift
        b.append(rrect(x, y, k, k, 16, fill))
        b.append(icon(ic, x + k / 2 - 24, y + k / 2 - 24, 48, c['onPrimary'] if i == 0 else c['onSurface'] if i > 1 else c['onTertiaryContainer']))
    fk = ts * 1.07 + 16
    fx = rx + sel * (ts + gap) - (fk - ts) / 2
    b.append(rrect(fx, ry - (fk - ts) / 2 - 6 * max(0.0, 1 - abs(sel - round(sel)) * 2), fk, fk, 22, 'none', 'stroke="url(#frame)" stroke-width="4"'))
    # Dock with the round system buttons.
    dw = 6 * 52 + 24
    dx, dy = tx + (tw - dw) / 2, ty + 318
    b.append(rrect(dx, dy, dw, 56, 28, c['container']))
    strong = {'#F6A35C': '#B35C00', '#6DD58C': '#1E8E3E', '#7CACF8': '#1A73E8', '#5AD5F9': '#00677F'}
    for i, (ic, col) in enumerate(DOCK):
        if col and mode == 'light':
            col = strong[col]
        b.append(icon(ic, dx + 26 + i * 52, dy + 14, 28, col or c['onSurface']))
    b.append('</g>')
    # The TV's outline over everything.
    b.append(rrect(tx, ty, tw, th, 32, 'none', f'stroke="{c["outlineVariant"]}" stroke-width="2"'))
    b.append('</g>')
    open(out or f'{OUT}/banner-{mode}.svg', 'w').write(svg(W, H, b, 'Axon Launcher: a calm home screen for Android TV and Google TV'))


FEATURES = [
    ('system_update', 'cookie', 'primaryContainer', 'onPrimaryContainer', 'Updates itself',
     ['Every release is offered on the TV', 'and installs with one press.']),
    ('search', 'sunny', 'tertiaryContainer', 'onTertiaryContainer', 'One search for every service',
     ['Movies and shows from all services,', 'with the app they stream on.']),
    ('swap_horiz', 'clover', 'secondaryContainer', 'onSecondaryContainer', 'Your row, your order',
     ['Move apps with the remote; arrows', 'show where a tile can still go.']),
    ('music_note', 'cookie12', 'primaryContainer', 'onPrimaryContainer', 'Now playing',
     ['Cover and live progress at the top,', 'one press from the app that plays.']),
    ('translate', 'cookie4', 'tertiaryContainer', 'onTertiaryContainer', 'Speaks your language',
     ['16 languages, right to left too,', "and your country's catalogue."]),
    ('bolt', 'sunny', 'secondaryContainer', 'onSecondaryContainer', 'Calm and fast',
     ['Nothing redraws while it is idle,', 'so the remote always answers.']),
]


def features(c, mode):
    W, cw, ch, gap = 1280, 410, 236, 25
    H = 2 * ch + gap
    b = []
    for i, (ic, sh, bg, fg, title, body) in enumerate(FEATURES):
        x, y = (i % 3) * (cw + gap), (i // 3) * (ch + gap)
        b.append(rrect(x, y, cw, ch, 28, c['container']))
        b.append(shape(sh, x + 66, y + 66, 36, c[bg], rot=0.3 * i))
        b.append(icon(ic, x + 50, y + 50, 32, c[fg]))
        b.append(text(title, x + 32, y + 152, 25, 600, c['onSurface'])[0])
        for j, line in enumerate(body):
            b.append(text(line, x + 32, y + 184 + j * 25, 18, 400, c['onSurfaceVariant'])[0])
    open(f'{OUT}/features-{mode}.svg', 'w').write(svg(W, H, b, 'Features: updates itself, one search for every service, '
                                                     'your row in your order, now playing, speaks your language, calm and fast'))


HEADERS = {
    'developers': ('code_blocks', 'cookie', 'Developer guide', 'Build, test and release Axon Launcher'),
    'justwatch': ('movie', 'cookie12', 'From JustWatch to TMDB', 'Why the movie search changed its catalogue'),
    'troubleshooting': ('build', 'sunny', 'Troubleshooting', "When something doesn't work as it should"),
}


def header(key, c, mode):
    ic, sh, title, sub = HEADERS[key]
    W, H = 1280, 200
    b = [f'<defs><clipPath id="card"><rect width="{W}" height="{H}" rx="32"/></clipPath></defs>',
         '<g clip-path="url(#card)">', rrect(0, 0, W, H, 0, c['container']),
         shape('cookie', 1190, 30, 140, c['primaryContainer'], rot=0.5, extra='opacity="0.8"'),
         shape('sunny', 1060, 210, 70, c['tertiaryContainer'], extra='opacity="0.8"'),
         shape(sh, 100, 100, 52, c['primaryContainer']), icon(ic, 76, 76, 48, c['onPrimaryContainer']),
         text(title, 184, 100, 52, 700, c['onSurface'], rond=60)[0],
         text(sub, 186, 142, 22, 400, c['onSurfaceVariant'])[0], '</g>']
    open(f'{OUT}/header-{key}-{mode}.svg', 'w').write(svg(W, H, b, f'{title}: {sub}'))


def chips():
    # Readable on GitHub's light and dark pages: the light scheme's containers, as in the app's update window.
    for key, label, bg, fg in [('new', 'New', '#B8EAFF', '#001F28'), ('fix', 'Fix', '#E2DFFF', '#181836')]:
        W, H = 56, 24
        b = [rrect(0, 0, W, H, 12, bg), text(label, W / 2, 17, 14, 600, fg, anchor='middle')[0]]
        open(f'{OUT}/chip-{key}.svg', 'w').write(svg(W, H, b, label))



# ---- Diagrams and explainers ------------------------------------------------------------------------------------

def arrow(x1, y1, x2, y2, color, sw=3, head=10, dash=False):
    """A straight connector with a rounded arrowhead at (x2, y2)."""
    import math
    a = math.atan2(y2 - y1, x2 - x1)
    hx1, hy1 = x2 - head * math.cos(a - 0.5), y2 - head * math.sin(a - 0.5)
    hx2, hy2 = x2 - head * math.cos(a + 0.5), y2 - head * math.sin(a + 0.5)
    d = ' stroke-dasharray="2 9"' if dash else ''
    return (f'<path d="M{x1:.1f},{y1:.1f} L{x2:.1f},{y2:.1f}" stroke="{color}" stroke-width="{sw}" stroke-linecap="round" fill="none"{d}/>'
            f'<path d="M{hx1:.1f},{hy1:.1f} L{x2:.1f},{y2:.1f} L{hx2:.1f},{hy2:.1f}" stroke="{color}" stroke-width="{sw}" '
            f'stroke-linecap="round" stroke-linejoin="round" fill="none"/>')


def lines(b, x, y, rows, size, color, lh=None, wght=400, anchor='start'):
    for j, line in enumerate(rows):
        b.append(text(line, x, y + j * (lh or size * 1.4), size, wght, color, anchor=anchor)[0])


def card_icon(b, c, x, y, sh, ic, tone='primary', r=30, rot=0.0):
    b.append(shape(sh, x, y, r, c[f'{tone}Container'], rot=rot))
    b.append(icon(ic, x - r * 0.62, y - r * 0.62, r * 1.24, c[f'on{tone[0].upper()}{tone[1:]}Container']))


def architecture(c, mode):
    W, H = 1280, 600
    b = []
    def box(x, y, w, h, ic, title, sub, tone='secondary', sh='cookie'):
        b.append(rrect(x, y, w, h, 24, c['container']))
        card_icon(b, c, x + 44, y + h / 2, sh, ic, tone, 24)
        b.append(text(title, x + 84, y + h / 2 - 4, 21, 600, c['onSurface'])[0])
        b.append(text(sub, x + 84, y + h / 2 + 22, 15, 400, c['onSurfaceVariant'])[0])
    # Centre: the home screen.
    b.append(rrect(420, 170, 440, 260, 32, c['primaryContainer']))
    b.append(icon('dashboard', 450, 200, 40, c['onPrimaryContainer']))
    b.append(text('HomeActivity', 502, 232, 30, 700, c['onPrimaryContainer'], rond=60)[0])
    lines(b, 452, 280, ['Jetpack Compose screens: home, all apps,', 'search, settings, update window,',
                        'developer menu. State, actions, ADB', 'commands, network debugging.'], 18, c['onPrimaryContainer'], 27)
    left = [('settings_remote', 'KeyRemapService', 'Home and remote buttons', 'tertiary', 40),
            ('music_note', 'MediaNotificationService', 'What plays, for the player', 'tertiary', 250),
            ('layers', 'ProgressSurface', 'Progress bar, own thread', 'tertiary', 460)]
    right = [('system_update', 'Updater', 'GitHub releases, install', 'secondary', 40),
             ('search', 'ContentSearch', 'Movies and shows, TMDB', 'secondary', 250),
             ('partly_cloudy_day', 'Weather', 'ipwho.is and Open-Meteo', 'secondary', 460)]
    for ic, t, sub, tone, y in left:
        box(20, y, 340, 100, ic, t, sub, tone)
        b.append(arrow(366, y + 50, 414, 300 + (y - 250) * 0.35, c['outline']))
    for ic, t, sub, tone, y in right:
        box(920, y, 340, 100, ic, t, sub, tone, 'sunny')
        b.append(arrow(866, 300 + (y - 250) * 0.35, 914, y + 50, c['outline']))
    b.append(text('Services', 190, 22, 16, 600, c['onSurfaceVariant'], anchor='middle')[0])
    b.append(text('Data from outside', 1090, 22, 16, 600, c['onSurfaceVariant'], anchor='middle')[0])
    b.append(text('Local only: CrashLog, Backup, DevTools', 640, 470, 17, 500, c['onSurfaceVariant'], anchor='middle')[0])
    open(f'{OUT}/architecture-{mode}.svg', 'w').write(svg(W, H, b, 'Architecture: HomeActivity in the centre; '
         'KeyRemapService, MediaNotificationService and ProgressSurface feed it; Updater, ContentSearch and Weather '
         'fetch data from outside'))


def banner_gif(c, mode, fps=20, seconds=7.2):
    """The banner, animated: the focus walks over three tiles and back, the player's wave travels. Each frame is
    drawn on GitHub's page colour, so the round corners need no transparency."""
    import subprocess, tempfile, shutil
    def ease(u):
        return u * u * (3 - 2 * u)
    # (time in s, focus position): hold, move, hold ...; ends where it starts, so the loop is seamless.
    keys = [(0, 0), (1.4, 0), (1.75, 1), (3.15, 1), (3.5, 2), (4.9, 2), (5.45, 0), (7.2, 0)]
    def sel_at(t):
        for (t0, s0), (t1, s1) in zip(keys, keys[1:]):
            if t0 <= t <= t1:
                return s0 + (s1 - s0) * ease((t - t0) / (t1 - t0)) if t1 > t0 else s1
        return 0
    n = int(fps * seconds)
    tmp = tempfile.mkdtemp()
    bg = '#0d1117' if mode == 'dark' else '#ffffff'
    for f in range(n):
        t = f / fps
        sv = os.path.join(tmp, f'f{f:03d}.svg')
        banner(c, mode, sel=sel_at(t), phase=t / seconds * 6, out=sv)   # six whole waves per loop
        subprocess.run(['rsvg-convert', '-w', '1280', '-b', bg, sv, '-o', sv[:-4] + '.png'], check=True)
    gif = os.path.join(OUT, f'banner-{mode}.gif')
    subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-framerate', str(fps), '-i', os.path.join(tmp, 'f%03d.png'),
                    '-vf', 'split[a][b];[a]palettegen=max_colors=128:stats_mode=full[p];[b][p]paletteuse=dither=sierra2_4a:diff_mode=rectangle',
                    '-loop', '0', gif], check=True)
    shutil.rmtree(tmp)


for mode, c in (('dark', DARK), ('light', LIGHT)):
    banner(c, mode)
    if ANIMATE:
        banner_gif(c, mode)
    features(c, mode)
    for k in HEADERS:
        header(k, c, mode)
    architecture(c, mode)
chips()
print(sorted(os.listdir(OUT)))
