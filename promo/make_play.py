#!/usr/bin/env python3
"""Google Play listing graphics for VaultSpec Drive (com.vaultspec.drive).

  python promo/make_play.py

Reads the emulator captures in promo/play/raw/ (debug build, sample files, demo-mode status bar: phone 1080×2424,
tablet 2560×1600) and writes to promo/play/:
  icon-512.png              512×512 app icon, full square (Google applies the rounded mask itself)
  feature-graphic.png       1024×500
  phone/01-….png …          1440×2560 (9:16) phone screenshots
  tablet/01-….png …         2560×1600 (16:10) tablet screenshots, for both the 7-inch and 10-inch slots
  alt-text.txt              caption and alt text for every screenshot

Google's rules for the screenshots: text no more than 20% of the image (here it stays in the top 18%), no
"best", "#1", "free", "new" or calls to action, no other store's badge, no notifications in the status bar.
Every file and photo in the captures is made-up sample data. Needs Pillow and NumPy.
"""
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

HERE = Path(__file__).resolve().parent
ROOT = HERE / "play"
RAW = ROOT / "raw"
FONTS = HERE.parent / "app/src/main/res/font"

INK = (11, 11, 14)
TEAL, DEEP = (31, 207, 176), (11, 127, 140)       # the logo gradient, #1FCFB0 → #0B7F8C
WHITE, MUTED = (250, 250, 252), (168, 168, 178)

TEXT_SHARE = 0.18                                 # Google allows 20%

# Order matters: the first two do most of the converting.
PHONE = [
    dict(raw="home", title="Your files, locked\nbefore they leave",
         alt="VaultSpec Drive with sample folders for documents, photos, taxes and travel, encrypted on the phone"),
    dict(raw="grid", title="Photos stay private,\nthumbnails too",
         alt="A grid of sample family photos whose thumbnails are encrypted along with the photos"),
    dict(raw="link", title="Share links that keep\nthe key to yourself",
         alt="A shared folder link whose key sits after the #, the part VaultSpec's servers never receive"),
    dict(raw="search", title="Search every folder,\nright on your phone",
         alt="Searching for pdf finds six sample documents across Documents, Home and Taxes 2026"),
    dict(raw="backup", title="Camera backup,\nencrypted first",
         alt="Photo backup settings: up to date, encrypted on the phone at full quality, Wi-Fi only option"),
    dict(raw="versions", title="Go back to an\nearlier version",
         alt="Three saved versions of a packing list, with buttons to open, restore or delete each one"),
    dict(raw="offline", title="Keep files with you,\neven offline",
         alt="The Offline tab with a passport scan, rental agreement and packing list kept on the phone"),
    dict(raw="preview", title="Look through photos\nwithout a trace",
         alt="A sample photo of a sunset over a lake, opened full screen inside VaultSpec Drive"),
]

TABLET = [
    dict(raw="tab-photo", title="Made for tablets and foldables",
         alt="Tablet layout with a sidebar, a grid of sample Goa photos and the chosen photo open beside it"),
    dict(raw="tab-list", title="Preview without leaving the folder",
         alt="A sample packing list opened in a side pane next to the folder it lives in"),
    dict(raw="tab-search", title="Every folder, searched at once",
         alt="Search results for pdf across all folders, shown full width on a tablet"),
]

LOGO_BARS = [(21, 34), (27, 42), (33, 52), (39, 62), (45, 72), (51, 78), (57, 78), (63, 72), (69, 62), (75, 52),
             (81, 42), (87, 34)]


def font(weight, size):
    return ImageFont.truetype(str(FONTS / f"inter_{weight}.ttf"), size)


def gradient(w, h, a=TEAL, b=DEEP, diagonal=False):
    if diagonal:
        yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
        t = ((xx / max(w - 1, 1)) + (yy / max(h - 1, 1)))[..., None] / 2
    else:
        t = np.linspace(0, 1, w)[None, :, None].repeat(h, axis=0)
    return Image.fromarray((np.array(a) * (1 - t) + np.array(b) * t).astype(np.uint8), "RGB")


def gradient_text(img, xy, text, fnt, anchor="la"):
    """Text filled with the teal brand gradient."""
    mask = Image.new("L", img.size, 0)
    ImageDraw.Draw(mask).text(xy, text, font=fnt, fill=255, anchor=anchor)
    box = mask.getbbox()
    if box:
        img.paste(gradient(box[2] - box[0], box[3] - box[1]), box[:2], mask.crop(box))


def backdrop(w, h, glows):
    """Ink with soft teal glows: [(cx, cy, radius, colour, strength), …] in fractions of the size."""
    base = np.full((h, w, 3), INK, dtype=np.float32)
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    for cx, cy, r, colour, k in glows:
        d = np.sqrt((xx - cx * w) ** 2 + (yy - cy * h) ** 2) / (r * max(w, h))
        a = (np.clip(1 - d, 0, 1) ** 2.2 * k)[..., None]
        base = base * (1 - a) + np.array(colour, np.float32) * a
    noise = np.random.default_rng(7).normal(0, 1.6, base.shape)    # a little grain stops banding
    return Image.fromarray(np.clip(base + noise, 0, 255).astype(np.uint8), "RGB")


def logo(size, square=False):
    """The Drive mark (app ui/Brand.kt DriveLogo, on its 108 grid): twelve white bars on the teal tile with a
    folder outline cut out of the bars. Drawn four times larger, then scaled down for smooth edges."""
    k = size * 4 / 108
    s = round(108 * k)
    tile = gradient(s, s, diagonal=True).convert("RGBA")
    bars = Image.new("L", (s, s), 0)
    d = ImageDraw.Draw(bars)
    for cx, h in LOGO_BARS:
        d.rounded_rectangle(((cx - 2) * k, (54 - h / 2) * k, (cx + 2) * k, (54 + h / 2) * k), radius=2 * k, fill=255)
    # M31 41 q0-4 4-4 h11 l5 5 h22 q4 0 4 4 v22 q0 4-4 4 h-38 q-4 0-4-4 z, stroked 4.5 wide with round joins
    def quad(p0, c, p1, n=12):
        return [((1 - t) ** 2 * p0[0] + 2 * (1 - t) * t * c[0] + t * t * p1[0],
                 (1 - t) ** 2 * p0[1] + 2 * (1 - t) * t * c[1] + t * t * p1[1]) for t in np.linspace(0, 1, n)]
    pts = (quad((31, 41), (31, 37), (35, 37)) + [(46, 37), (51, 42)] + quad((73, 42), (77, 42), (77, 46))
           + quad((77, 68), (77, 72), (73, 72)) + quad((35, 72), (31, 72), (31, 68)) + [(31, 41)])
    pts = [(x * k, y * k) for x, y in pts]
    w = 4.5 * k
    d.line(pts, fill=0, width=round(w), joint="curve")
    for x, y in pts:
        d.ellipse((x - w / 2, y - w / 2, x + w / 2, y + w / 2), fill=0)
    white = Image.new("RGBA", (s, s), (255, 255, 255, 255))
    tile.paste(white, (0, 0), bars)
    if not square:
        mask = Image.new("L", (s, s), 0)
        ImageDraw.Draw(mask).rounded_rectangle((0, 0, s - 1, s - 1), radius=24.3 * k, fill=255)
        tile.putalpha(mask)
    return tile.resize((size, size), Image.LANCZOS)


def tidy_link(shot):
    """The link capture came from the local test server, so its address read http://localhost:5191/…. Writes
    the address the release build makes (drive.vaultspec.me) over it. The ID and key are from a throwaway local
    test account."""
    box = (64, 1926, 1016, 2076)
    bg = shot.getpixel((80, 1940))
    d = ImageDraw.Draw(shot)
    d.rounded_rectangle(box, radius=40, fill=bg)
    f = font("regular", 33)
    d.text((96, 1978), "https://drive.vaultspec.me/s/3ceb5c5d-d6a7-4dbd", font=f, fill=(236, 236, 240), anchor="lm")
    d.text((96, 2025), "-b082-b50181492070#mzx3HpNb-UHuJvr2xvxc…", font=f, fill=(236, 236, 240), anchor="lm")
    return shot


def device(shot, width, radius_share=0.08, camera=True):
    """The screen with rounded corners inside a slim dark bezel, as RGBA."""
    sh = round(shot.height * width / shot.width)
    screen = shot.resize((width, sh), Image.LANCZOS)
    bezel = max(6, round(min(width, sh) * 0.0145))
    radius = round(min(width, sh) * radius_share)
    out = Image.new("RGBA", (width + bezel * 2, sh + bezel * 2), (0, 0, 0, 0))
    d = ImageDraw.Draw(out)
    d.rounded_rectangle((0, 0, out.width - 1, out.height - 1), radius=radius + bezel, fill=(6, 6, 8, 255))
    d.rounded_rectangle((1, 1, out.width - 2, out.height - 2), radius=radius + bezel, outline=(58, 58, 66, 255), width=3)
    mask = Image.new("L", (width * 2, sh * 2), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, width * 2 - 1, sh * 2 - 1), radius=radius * 2, fill=255)
    out.paste(screen, (bezel, bezel), mask.resize((width, sh), Image.LANCZOS))
    if camera:    # punch-hole camera
        cx, cy, r = out.width // 2, bezel + round(width * 0.047), max(4, round(width * 0.0136))
        d.ellipse((cx - r, cy - r, cx + r, cy + r), fill=(0, 0, 0, 255))
    return out


def drop_shadow(img, layer, xy, blur=46, alpha=200, dy=30):
    a = layer.split()[3].point(lambda v: v * alpha // 255)
    sh = Image.new("RGBA", layer.size, (0, 0, 0, 0))
    sh.putalpha(a)
    pad = blur * 3
    canvas = Image.new("RGBA", (layer.width + pad * 2, layer.height + pad * 2), (0, 0, 0, 0))
    canvas.paste(sh, (pad, pad))
    canvas = canvas.filter(ImageFilter.GaussianBlur(blur))
    img.paste(canvas, (xy[0] - pad, xy[1] - pad + dy), canvas)


def load(name):
    shot = Image.open(RAW / f"{name}.png").convert("RGB")
    return tidy_link(shot) if name == "link" else shot


def caption(img, d, lines, top, size, min_size, limit, name):
    """Centred white title, shrunk until every line fits; fails if it would pass Google's text limit."""
    w = img.width
    while size > min_size and max(d.textlength(l, font=font("bold", size)) for l in lines) > w - 160:
        size -= 2
    fnt, lead = font("bold", size), int(size * 1.1)
    y = top
    for line in lines:
        d.text((w / 2, y), line, font=fnt, fill=WHITE, anchor="ma")
        y += lead
    bottom = y - lead + size
    assert bottom <= limit, f"{name}: caption reaches {bottom}px, limit {limit}"


def phone_shot(spec, i):
    w, h = 1440, 2560
    flip = i % 2 == 0
    img = backdrop(w, h, [
        (0.85 if flip else 0.15, 0.28, 0.62, TEAL, 0.30),
        (0.15 if flip else 0.85, 0.80, 0.70, DEEP, 0.42),
        (0.50, 1.05, 0.55, (6, 70, 80), 0.6),
    ])
    caption(img, ImageDraw.Draw(img), spec["title"].split("\n"), 150, 108, 70, int(h * TEXT_SHARE), spec["raw"])
    # The whole phone shows, so sheets that open from the bottom (link, versions, backup) are readable
    ph = device(load(spec["raw"]), 880)
    x, y = (w - ph.width) // 2, 500
    assert y + ph.height <= h - 40, f"{spec['raw']}: phone runs off the bottom"
    drop_shadow(img, ph, (x, y))
    img.paste(ph, (x, y), ph)
    return img.convert("RGB")


def tablet_shot(spec, i):
    w, h = 2560, 1600
    flip = i % 2 == 0
    img = backdrop(w, h, [
        (0.85 if flip else 0.15, 0.20, 0.55, TEAL, 0.28),
        (0.15 if flip else 0.85, 0.90, 0.60, DEEP, 0.40),
    ])
    caption(img, ImageDraw.Draw(img), [spec["title"]], 96, 96, 64, int(h * TEXT_SHARE), spec["raw"])
    tab = device(load(spec["raw"]), 2080, radius_share=0.035, camera=False)
    x = (w - tab.width) // 2
    drop_shadow(img, tab, (x, 300), blur=40)
    img.paste(tab, (x, 300), tab)
    return img.convert("RGB")


def feature_graphic():
    fw, fh = 1024, 500
    img = backdrop(fw, fh, [(0.80, 0.40, 0.55, TEAL, 0.38), (1.0, 1.0, 0.5, DEEP, 0.55), (0.05, 0.0, 0.4, (6, 60, 70), 0.6)])
    # Phone on the right, tilted a little and cropped by the bottom edge
    ph = device(load("grid"), 300).rotate(-7, resample=Image.BICUBIC, expand=True)
    px, py = 690, 48
    drop_shadow(img, ph, (px, py), blur=24, dy=14)
    img.paste(ph, (px, py), ph)

    d = ImageDraw.Draw(img)
    mark = logo(84)
    img.paste(mark, (72, 70), mark)
    d.text((72, 236), "VaultSpec Drive", font=font("bold", 64), fill=WHITE, anchor="ls")
    d.text((72, 292), "Files and photos, locked on your device.", font=font("medium", 28), fill=(222, 222, 230), anchor="ls")
    gradient_text(img, (72, 336), "Post-quantum encrypted.", font("bold", 28), anchor="ls")
    d.text((72, 420), "Open source  ·  End-to-end encrypted  ·  Photo backup", font=font("medium", 19), fill=MUTED, anchor="ls")
    return img


def slug(title):
    return "-".join("".join(c.lower() if c.isalnum() else " " for c in title).split())


def write(specs, folder, make, notes):
    out = ROOT / folder
    out.mkdir(parents=True, exist_ok=True)
    for old in out.glob("*.png"):
        old.unlink()
    for i, spec in enumerate(specs, start=1):
        img = make(spec, i)
        path = out / f"{i:02d}-{slug(spec['title'])}.png"
        img.save(path, optimize=True)
        assert len(spec["alt"]) <= 140, f"alt text too long ({len(spec['alt'])}): {spec['alt']}"
        notes.append(f"{folder}/{path.name}\n  caption: {spec['title'].replace(chr(10), ' ')}\n"
                     f"  alt ({len(spec['alt'])}): {spec['alt']}\n")
        print(f"{folder}/{path.name}", img.size)


def main():
    logo(512, square=True).convert("RGB").save(ROOT / "icon-512.png", optimize=True)
    feature_graphic().save(ROOT / "feature-graphic.png", optimize=True)
    notes = []
    write(PHONE, "phone", phone_shot, notes)
    write(TABLET, "tablet", tablet_shot, notes)
    (ROOT / "alt-text.txt").write_text("\n".join(notes))


if __name__ == "__main__":
    main()
