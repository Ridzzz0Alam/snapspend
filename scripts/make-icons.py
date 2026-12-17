"""Generate Snap Spend's app icon, adaptive layers, legacy mipmaps, and splash image.

The mark is a modernized 6-blade camera aperture in Snap Spend's original
six category colours (coral-red, orange, yellow, green, blue, purple) framing
a centered white receipt with crisp dark stripes, on dark navy (#181C2C).

Run from the project root:  python3 scripts/make-icons.py
Writes into the Kotlin app's res/drawable-nodpi and res/mipmap-* folders.
Requires Pillow. Drawn at 4x and downsampled.
"""
import math
from PIL import Image, ImageDraw, ImageFilter

NAVY = (24, 28, 44, 255)          # #181C2C
WHITE = (255, 255, 255, 255)
STRIPE_LINE = (34, 38, 52, 255)   # dark charcoal receipt item stripes
STRIPE_TOTAL = (16, 20, 32, 255)  # bold near-black total stripe
BLADES = [
    (220, 68, 74, 255),    # #DC444A deeper coral-red
    (224, 134, 34, 255),   # #E08622 deeper amber-orange
    (218, 176, 36, 255),   # #DAB024 deeper golden-yellow
    (44, 172, 104, 255),   # #2CAC68 deeper emerald-green
    (40, 132, 224, 255),   # #2884E0 deeper azure-blue
    (128, 82, 222, 255),   # #8052DE deeper royal-purple
]
SS = 4
RES_DIR = "kotlin-app/app/src/main/res"
DRAWABLE_OUT = f"{RES_DIR}/drawable-nodpi"
MIPMAP_SIZES = {
    "mdpi": 48,
    "hdpi": 72,
    "xhdpi": 96,
    "xxhdpi": 144,
    "xxxhdpi": 192,
}


def aperture_layers(S: int, cx: float, cy: float, r: float):
    """Return (colour layer, silhouette mask) of the 6-blade aperture ring."""
    inner = r * 0.54
    gap = r * 0.068
    hexa = [
        (
            cx + inner * math.cos(math.radians(60 * k - 60)),
            cy + inner * math.sin(math.radians(60 * k - 60)),
        )
        for k in range(6)
    ]
    # Ray k starts at hexagon vertex k and continues the edge (k+1 -> k).
    rays = []
    for k in range(6):
        x, y = hexa[k]
        nx, ny = hexa[(k + 1) % 6]
        dx, dy = x - nx, y - ny
        L = math.hypot(dx, dy)
        rays.append((x, y, dx / L, dy / L))

    disc = Image.new("L", (S, S), 0)
    ImageDraw.Draw(disc).ellipse((cx - r, cy - r, cx + r, cy + r), fill=255)

    colour = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    far = r * 3
    for k in range(6):
        x0, y0, dx0, dy0 = rays[k]
        px, py = hexa[k - 1]
        ux, uy = px - x0, py - y0
        L = math.hypot(ux, uy)
        poly = [
            (x0, y0),
            (x0 + dx0 * far, y0 + dy0 * far),
            (x0 + ux / L * far, y0 + uy / L * far),
        ]
        m = Image.new("L", (S, S), 0)
        ImageDraw.Draw(m).polygon(poly, fill=255)
        colour.paste(BLADES[k], mask=m)

    cut = Image.new("L", (S, S), 0)
    cd = ImageDraw.Draw(cut)
    cd.polygon(hexa, fill=255)
    for x, y, dx, dy in rays:
        cd.line((x, y, x + dx * far, y + dy * far), fill=255, width=max(1, int(round(gap))))

    shape = Image.new("L", (S, S), 0)
    shape.paste(disc, mask=disc)
    shape.paste(0, mask=cut)

    out = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    out.paste(colour, mask=shape)
    return out, shape


def receipt_layer(w: float, h: float, teeth: int = 4, mono: bool = False):
    """Centered white receipt (rounded top, serrated bottom) with dark stripes and bold total bar.

    In `mono` mode, text stripes and the total bar are punched out transparently so the
    receipt remains recognizable on Android 13+ monochrome themed icons.
    """
    iw = int(round(w))
    ih = int(round(h))
    img = Image.new("RGBA", (iw + 4, ih + 4), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    rad = iw * 0.10
    tooth = iw / teeth
    depth = tooth * 0.44

    pts = [(2, 2 + rad), (2 + iw, 2 + rad), (2 + iw, 2 + ih - depth)]
    for i in range(teeth):
        x0 = 2 + iw - i * tooth
        pts.append((x0 - tooth / 2, 2 + ih))
        pts.append((x0 - tooth, 2 + ih - depth))
    d.polygon(pts, fill=WHITE)
    d.rounded_rectangle((2, 2, 2 + iw, 2 + rad * 3.0), radius=rad, fill=WHITE)

    line_fill = (0, 0, 0, 0) if mono else STRIPE_LINE
    total_fill = (0, 0, 0, 0) if mono else STRIPE_TOTAL

    lh = ih * 0.055
    gap = ih * 0.125
    start_y = 2 + ih * 0.15
    for i, frac in enumerate((0.68, 0.48, 0.58)):
        y = start_y + i * gap
        d.rounded_rectangle(
            (2 + iw * 0.16, y, 2 + iw * (0.16 + frac), y + lh),
            radius=lh / 2,
            fill=line_fill,
        )

    th = ih * 0.08
    ty = 2 + ih * 0.64
    d.rounded_rectangle(
        (2 + iw * 0.16, ty, 2 + iw * 0.84, ty + th),
        radius=th / 2,
        fill=total_fill,
    )
    return img


def mark(size: int, scale: float = 1.0, mono: bool = False) -> Image.Image:
    """The modernized shutter-receipt mark on transparent."""
    S = size * SS
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    c = S / 2

    def sz(f: float) -> float:
        return f * S * scale

    ar = sz(0.325)
    colour, shape = aperture_layers(S, c, c, ar)
    if mono:
        img.paste(WHITE, mask=shape)
    else:
        img.alpha_composite(colour)

    rw, rh = sz(0.215), sz(0.275)
    rec_solid = receipt_layer(rw, rh, teeth=4, mono=False)
    rec = receipt_layer(rw, rh, teeth=4, mono=mono)
    pos = (int(round(c - rec.width / 2)), int(round(c - rec.height / 2)))

    alpha = rec_solid.split()[3]
    border = int(round(sz(0.024)))
    halo = Image.new("L", (S, S), 0)
    halo.paste(alpha, pos)
    halo = halo.filter(ImageFilter.GaussianBlur(border / 2)).point(lambda v: 255 if v > 8 else 0)
    img.paste((0, 0, 0, 0), mask=halo)
    img.alpha_composite(rec, pos)
    return img.resize((size, size), Image.LANCZOS)


def main():
    # Adaptive icon: mark fits comfortably inside the central 66% safe circle
    # (diameter = 2 * 0.325 * 0.82 = 53.3% of the 108dp canvas, ~80% of the 72dp viewport).
    mark(1024, scale=0.82).save(f"{DRAWABLE_OUT}/ic_launcher_foreground.png")
    bg_1024 = Image.new("RGBA", (1024, 1024), NAVY)
    bg_1024.save(f"{DRAWABLE_OUT}/ic_launcher_background_image.png")
    mark(1024, scale=0.82, mono=True).save(f"{DRAWABLE_OUT}/ic_launcher_monochrome.png")

    # Splash: the mark on a dark-navy circle, transparent outside.
    S = 1024 * SS
    disc_mask = Image.new("L", (S, S), 0)
    ImageDraw.Draw(disc_mask).ellipse((0, 0, S - 1, S - 1), fill=255)
    disc_mask = disc_mask.resize((1024, 1024), Image.LANCZOS)
    splash = Image.new("RGBA", (1024, 1024), (0, 0, 0, 0))
    splash.paste(bg_1024, (0, 0), mask=disc_mask)
    splash.alpha_composite(mark(1024, scale=1.0))
    splash.save(f"{DRAWABLE_OUT}/splash_icon.png")

    # Legacy pre-API-26 launcher mipmaps (square full-bleed + circular round variant).
    full_square = bg_1024.copy()
    full_square.alpha_composite(mark(1024, scale=1.0))
    full_round = splash

    for density, px in MIPMAP_SIZES.items():
        mdir = f"{RES_DIR}/mipmap-{density}"
        full_square.resize((px, px), Image.LANCZOS).save(f"{mdir}/ic_launcher.png")
        full_round.resize((px, px), Image.LANCZOS).save(f"{mdir}/ic_launcher_round.png")


if __name__ == "__main__":
    main()
