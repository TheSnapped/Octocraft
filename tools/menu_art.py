"""The main menu's pictures: a sea chart engraved from the mod's own world map, and the Octocraft title.
Run from the repo folder: python tools/menu_art.py"""
import glob, math, os, re
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont
from scipy import ndimage as nd

A = 'src/main/resources/assets/octocraft/'
OUT = A + 'textures/gui/menu/'
FONTS = 'C:/Windows/Fonts/'
W, H = 2688, 1344                      # the z4 tiles: 16 blocks a pixel


def world():
    im = Image.new('RGB', (W, H))
    for p in glob.glob(A + 'worldmap/z4/*.png'):
        x, z = map(int, re.findall(r'(-?\d+)_(-?\d+)\.png', p)[0])
        im.paste(Image.open(p).convert('RGB'), (x * 512 + W // 2, z * 512 + H // 2))
    return np.asarray(im).astype(float)


def noise(rng, size, blur):
    n = nd.gaussian_filter(rng.standard_normal(size), blur, mode='wrap')
    return n / np.abs(n).max()


def chart():
    rng = np.random.default_rng(1836)
    px = world()
    r, g, b = px[..., 0], px[..., 1], px[..., 2]
    lum = px.mean(-1)
    sea = (b > r + 12) & (b > g + 4) | (lum < 6)
    sea = nd.binary_opening(nd.binary_closing(sea), iterations=1)
    lab, n = nd.label(~sea)                                   # specks of land out
    size = nd.sum(~sea, lab, range(1, n + 1))
    land = np.isin(lab, 1 + np.flatnonzero(size > 14))
    off = nd.distance_transform_edt(~land)                    # pixels out to sea
    paper = np.array([222, 198, 152.]) + 10 * noise(rng, (H, W), 60)[..., None] + 5 * noise(rng, (H, W), 2)[..., None]
    ink = np.zeros((H, W))
    for k, at in enumerate((3.5, 7.5, 12.5, 18.5, 26)):       # the engraver's water lines, fainter as they go out
        ink = np.maximum(ink, np.clip(1 - np.abs(off - at) / 0.8, 0, 1) * (0.5 - 0.09 * k))
    # hills: the light from the north-west on the map's own shading
    soft = nd.gaussian_filter(lum, 1.2)
    hill = np.clip((nd.sobel(soft, 1) + nd.sobel(soft, 0)) / 60, -1, 1)
    img = paper.copy()
    img[~land] = img[~land] * np.array([0.86, 0.90, 0.92])
    img[land] = img[land] * np.array([1.03, 1.0, 0.94])
    img += (hill * 16 * land)[..., None]
    lines = np.zeros((H, W))
    for d in range(0, 360, 15):                                # the graticule
        lines[:, int(d / 360 * W)] = 0.16
    for d in range(0, 180, 15):
        lines[int(d / 180 * H)] = 0.16 if d != 90 else 0.3
    ink = np.maximum(ink, lines)
    edge = land & (off == 0) & nd.binary_dilation(~land)
    ink = np.maximum(ink, nd.gaussian_filter(edge.astype(float), 0.5) * 1.25)
    ink = np.clip(ink, 0, 0.95)[..., None]
    img = img * (1 - ink) + np.array([58, 36, 20.]) * ink
    im = Image.fromarray(np.clip(img, 0, 255).astype('uint8'))
    rose(im, int(W * 0.13), int(H * 0.66), 92)                 # the South Pacific
    rose(im, int(W * 0.395), int(H * 0.74), 60)
    im = im.quantize(192, dither=Image.Dither.FLOYDSTEINBERG)
    im.save(OUT + 'chart.png', optimize=True)


def rose(im, cx, cy, r):
    k = 4
    s = Image.new('RGBA', (r * 3 * k, r * 3 * k))
    d = ImageDraw.Draw(s)
    c = s.width / 2
    dark, pale = (70, 42, 24, 255), (226, 204, 160, 255)
    for q in (1.0, 0.94, 0.62):
        d.ellipse([c - r * q * k, c - r * q * k, c + r * q * k, c + r * q * k], outline=dark, width=k)
    for i in range(64):
        a = math.radians(i * 5.625)
        d.line([c + math.sin(a) * r * 0.94 * k, c - math.cos(a) * r * 0.94 * k, c + math.sin(a) * r * k, c - math.cos(a) * r * k], fill=dark, width=k)
    for off, l, w in ((22.5, 0.6, 0.10), (45, 0.8, 0.14), (0, 1.18, 0.17)):
        step = 45 if off == 22.5 else 90
        for i in range(360 // step):
            a = math.radians(off + i * step)
            tip = (c + math.sin(a) * r * l * k, c - math.cos(a) * r * l * k)
            for sgn, col in ((-1, pale), (1, dark)):
                b = a + sgn * math.pi / (8 if off == 22.5 else 4)
                d.polygon([(c, c), tip, (c + math.sin(b) * r * w * k * 1.2, c - math.cos(b) * r * w * k * 1.2)], fill=col, outline=dark)
    f = ImageFont.truetype(FONTS + 'GOUDOSB.TTF', int(r * 0.28 * k))
    d.text((c, c - r * 1.33 * k), 'N', font=f, fill=dark, anchor='mm')
    s = s.resize((r * 3, r * 3), Image.LANCZOS)
    im.paste(s, (cx - s.width // 2, cy - s.height // 2), s)


def title():
    k, w, h = 2, 1600, 330
    f = ImageFont.truetype(FONTS + 'ROCKEB.TTF', 205 * k)
    text, gap = 'OCTOCRAFT', 6 * k
    mask = Image.new('L', (w * k, h * k))
    d = ImageDraw.Draw(mask)
    total = sum(f.getlength(c) for c in text) + gap * (len(text) - 1)
    x = (w * k - total) / 2
    for c in text:
        d.text((x, h * k * 0.5), c, font=f, fill=255, anchor='lm')
        x += f.getlength(c) + gap
    m = np.asarray(mask) / 255.
    inside, outside = nd.distance_transform_edt(m > 0.5) / k, nd.distance_transform_edt(m <= 0.5) / k
    yy = np.linspace(0, 1, h * k)[:, None]
    out = np.zeros((h * k, w * k, 4))
    # the block behind the letters, down and to the right, like a shop front's
    depth = 11 * k
    solid = outside <= 5
    block = np.zeros_like(solid)
    for i in range(depth):
        block |= np.roll(np.roll(solid, i, 0), i * 2 // 3, 1)
    sh = nd.gaussian_filter(np.roll(block, 6 * k, 0).astype(float), 7 * k)
    out[..., 3] = np.clip(sh * 0.75, 0, 0.75) * 255
    out[block] = (46, 24, 14, 255)
    out[solid] = (92, 52, 26, 255)                            # the rim
    out[outside <= 2.5] = (30, 16, 10, 255)
    gold = np.array([250, 222, 142.]) * (1 - yy[..., None]) ** 0.6 + np.array([158, 96, 34.]) * (1 - (1 - yy[..., None]) ** 0.6)
    gold = np.broadcast_to(gold, (h * k, w * k, 3)).copy()
    lum = nd.gaussian_filter(inside.clip(0, 7), 1.2 * k)
    gold += np.clip((nd.sobel(lum, 0) + nd.sobel(lum, 1)) * 22, -60, 70)[..., None]      # a chamfered edge
    groove = (inside > 7.5) & (inside < 9.3)
    gold[groove] = gold[groove] * 0.42
    core = inside >= 9.3                                       # engraved lines across the face
    rule = (np.arange(h * k)[:, None] // (2 * k)) % 3 == 0
    gold[core & rule] = gold[core & rule] * 0.84
    letters = m > 0.5
    out[letters, :3] = np.clip(gold[letters], 0, 255)
    out[letters, 3] = 255
    im = Image.fromarray(out.astype('uint8'), 'RGBA').resize((w, h), Image.LANCZOS)
    im.save(OUT + 'title.png', optimize=True)


if __name__ == '__main__':
    os.makedirs(OUT, exist_ok=True)
    chart()
    title()
