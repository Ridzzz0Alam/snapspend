"""Generate Snap Spend's app icon and splash images (DECISIONS D77).

The mark is a camera aperture whose six blades are rainbow colours, like
spending categories, with a receipt tucked into its lower right, on dark navy.

Run from the project root:  python3 scripts/make-icons.py
Writes into assets/images/. Requires Pillow. Drawn at 4x and downsampled.
"""
import math
from PIL import Image, ImageDraw, ImageFilter

NAVY = (24, 28, 44, 255)       # #181C2C
WHITE = (255, 255, 255, 255)
INK = (200, 205, 220, 255)     # receipt text lines
BLADES = [
    (255, 107, 107, 255),  # coral
    (255, 179, 71, 255),   # orange
    (255, 221, 87, 255),   # yellow
    (88, 214, 141, 255),   # green
    (72, 170, 255, 255),   # blue
    (167, 120, 255, 255),  # violet
]
SS = 4
OUT = "assets/images"


def aperture_layers(S, cx, cy, r):
    """Return (colour layer, silhouette mask) of the aperture.

    Six straight blade edges run from the hexagonal opening out to the rim;
    every pixel of the ring is coloured by the blade it falls on.
    """
    inner = r * 0.40
    gap = r * 0.075
    hexa = [(cx + inner * math.cos(math.radians(60 * k - 60)),
             cy + inner * math.sin(math.radians(60 * k - 60))) for k in range(6)]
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
        # Blade k is the 60-degree wedge at vertex k between ray k and the
        # hexagon side running from vertex k towards vertex k-1 (which carries
        # on as ray k-1). The six wedges tile the ring around the opening.
        x0, y0, dx0, dy0 = rays[k]
        px, py = hexa[k - 1]
        ux, uy = px - x0, py - y0
        L = math.hypot(ux, uy)
        poly = [(x0, y0), (x0 + dx0 * far, y0 + dy0 * far),
                (x0 + ux / L * far, y0 + uy / L * far)]
        m = Image.new("L", (S, S), 0)
        ImageDraw.Draw(m).polygon(poly, fill=255)
        colour.paste(BLADES[k], mask=m)

    cut = Image.new("L", (S, S), 0)
    cd = ImageDraw.Draw(cut)
    cd.polygon(hexa, fill=255)
    for x, y, dx, dy in rays:
        cd.line((x, y, x + dx * far, y + dy * far), fill=255, width=int(gap))
    shape = Image.new("L", (S, S), 0)
    shape.paste(disc, mask=disc)
    shape.paste(0, mask=cut)
    out = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    out.paste(colour, mask=shape)
    return out, shape


def receipt_layer(w, h, teeth=5):
    """Receipt (white, rounded top, torn bottom) with text lines and a total bar."""
    img = Image.new("RGBA", (int(w) + 2, int(h) + 2), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    tooth = w / teeth
    depth = tooth * 0.5
    rad = w * 0.09
    pts = [(0, rad), (w, rad), (w, h - depth)]
    for i in range(teeth):
        x0 = w - i * tooth
        pts += [(x0 - tooth / 2, h), (x0 - tooth, h - depth)]
    d.polygon(pts, fill=WHITE)
    d.rounded_rectangle((0, 0, w, rad * 3), radius=rad, fill=WHITE)
    lh = h * 0.055
    for i, f in enumerate((0.70, 0.48, 0.60)):
        y = h * 0.15 + i * h * 0.13
        d.rounded_rectangle((w * 0.15, y, w * (0.15 + f), y + lh), radius=lh / 2, fill=INK)
    th = h * 0.08
    d.rounded_rectangle((w * 0.15, h * 0.62, w * 0.85, h * 0.62 + th), radius=th / 2, fill=NAVY)
    return img


def mark(size, scale=1.0, mono=False):
    """The full mark on transparent, `scale` = 1 fills a launcher-size canvas."""
    S = size * SS
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    c = S / 2

    def at(fx, fy):  # position relative to the centre, scaled
        return c + (fx - 0.5) * S * scale, c + (fy - 0.5) * S * scale

    ax, ay = at(0.45, 0.43)
    ar = 0.27 * S * scale
    colour, shape = aperture_layers(S, ax, ay, ar)
    if mono:
        img.paste(WHITE, mask=shape)
    else:
        img.alpha_composite(colour)

    rw, rh = 0.25 * S * scale, 0.33 * S * scale
    rec = receipt_layer(rw, rh).rotate(-12, resample=Image.BICUBIC, expand=True)
    rx, ry = at(0.63, 0.64)
    pos = (int(rx - rec.width / 2), int(ry - rec.height / 2))
    # navy outline so the receipt separates cleanly from the blades
    alpha = rec.split()[3]
    border = int(0.022 * S * scale)
    halo = Image.new("L", (S, S), 0)
    halo.paste(alpha, pos)
    # grow the outline: blur, then keep anything the blur reached (fast at 4x size)
    halo = halo.filter(ImageFilter.GaussianBlur(border / 2)).point(lambda v: 255 if v > 8 else 0)
    if mono:
        img.paste((0, 0, 0, 0), mask=halo)
        silhouette = Image.new("L", (S, S), 0)
        silhouette.paste(alpha, pos)
        img.paste(WHITE, mask=silhouette)
    else:
        img.paste((0, 0, 0, 0), mask=halo)
        img.alpha_composite(rec, pos)
    return img.resize((size, size), Image.LANCZOS)


def on(color, size, layer):
    base = Image.new("RGBA", (size, size), color)
    base.alpha_composite(layer)
    return base


def main():
    # Adaptive icon: everything must sit inside the central 66% safe circle.
    mark(1024, 0.74).save(f"{OUT}/android-icon-foreground.png")
    Image.new("RGBA", (1024, 1024), NAVY).save(f"{OUT}/android-icon-background.png")
    mark(1024, 0.74, mono=True).save(f"{OUT}/android-icon-monochrome.png")

    on(NAVY, 1024, mark(1024, 1.0)).convert("RGB").save(f"{OUT}/icon.png")
    on(NAVY, 48, mark(48, 1.1)).save(f"{OUT}/favicon.png")

    # Splash: the mark on a navy circle, transparent around it.
    S = 1024 * SS
    disc = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    ImageDraw.Draw(disc).ellipse((0, 0, S - 1, S - 1), fill=NAVY)
    disc = disc.resize((1024, 1024), Image.LANCZOS)
    disc.alpha_composite(mark(1024, 0.74))
    disc.save(f"{OUT}/splash-icon.png")


if __name__ == "__main__":
    main()
