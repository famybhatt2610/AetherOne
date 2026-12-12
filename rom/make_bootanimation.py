#!/usr/bin/env python3
"""
Generates an original holographic boot animation for Android (bootanimation.zip).

  part0 (plays once): rings assemble, text types in "SYSTEMS INITIALISING"
  part1 (loops until Android finishes booting): rings rotate, core pulses

Usage:  python3 make_bootanimation.py [--name AETHER] [--size 1280x720] [--fps 30]
Needs:  Pillow  (pip install pillow)
Output: bootanimation.zip next to this script (stored, uncompressed - required by Android)
"""
import argparse, math, os, shutil, tempfile, zipfile
from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageFont

CYAN = (0, 229, 255)
BG = (4, 5, 11)


def font(size):
    for f in ["/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
              "/System/Library/Fonts/Helvetica.ttc", "C:/Windows/Fonts/arial.ttf"]:
        if os.path.exists(f):
            return ImageFont.truetype(f, size)
    return ImageFont.load_default()


def ease(x):
    x = max(0.0, min(1.0, x))
    return 1 - (1 - x) ** 3


def frame(W, H, spin, appear, pulse, name, line, chars):
    img = Image.new("RGB", (W, H), BG)
    glow = Image.new("RGB", (W, H), (0, 0, 0))
    g, d = ImageDraw.Draw(glow), ImageDraw.Draw(img)
    cx, cy = W / 2, H * 0.44
    R = H * 0.30 * (0.6 + 0.4 * appear)
    a = appear

    def col(alpha):
        return tuple(int(BG[i] + (CYAN[i] - BG[i]) * alpha * a) for i in range(3))

    # tick dial
    for i in range(72):
        ang = math.radians(i * 5 + spin * 0.4)
        L = R * (0.07 if i % 6 == 0 else 0.035)
        x1, y1 = cx + math.cos(ang) * R, cy + math.sin(ang) * R
        x2, y2 = cx + math.cos(ang) * (R - L), cy + math.sin(ang) * (R - L)
        d.line([x1, y1, x2, y2], fill=col(0.6), width=2)

    # arc segments (with glow layer)
    r2 = R * 0.84
    box = [cx - r2, cy - r2, cx + r2, cy + r2]
    for k in range(3):
        st = -spin + k * 120
        g.arc(box, st, st + 78, fill=col(0.9), width=int(R * 0.09))
        d.arc(box, st, st + 78, fill=col(1.0), width=max(3, int(R * 0.025)))

    # thin ring + inner pulse ring
    r3 = R * 0.70
    d.ellipse([cx - r3, cy - r3, cx + r3, cy + r3], outline=col(0.25), width=2)
    r4 = R * 0.57
    g.ellipse([cx - r4, cy - r4, cx + r4, cy + r4], outline=col(0.5 + 0.5 * pulse), width=int(R * (0.05 + 0.08 * pulse)))
    d.ellipse([cx - r4, cy - r4, cx + r4, cy + r4], outline=col(0.9), width=3)

    # core triangle mark (original logo)
    s = R * 0.22
    tri = [(cx, cy - s), (cx + s * 0.9, cy + s * 0.75), (cx - s * 0.9, cy + s * 0.75)]
    g.polygon(tri, fill=col(0.6 + 0.4 * pulse))
    d.polygon(tri, outline=col(1.0), width=3)

    # additive glow
    img = ImageChops.add(img, glow.filter(ImageFilter.GaussianBlur(R * 0.06)))

    d = ImageDraw.Draw(img)
    f1, f2 = font(int(H * 0.055)), font(int(H * 0.026))
    title = " ".join(name.upper())
    tw = d.textlength(title, font=f1)
    d.text((cx - tw / 2, cy + R + H * 0.06), title, font=f1, fill=col(1.0))
    shown = line[:chars]
    lw = d.textlength(line, font=f2)
    d.text((cx - lw / 2, cy + R + H * 0.15), shown, font=f2, fill=col(0.6))
    return img


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--name", default="AETHER")
    ap.add_argument("--size", default="1280x720")
    ap.add_argument("--fps", type=int, default=30)
    args = ap.parse_args()
    W, H = map(int, args.size.lower().split("x"))
    fps = args.fps
    here = os.path.dirname(os.path.abspath(__file__))
    out = os.path.join(here, "bootanimation.zip")
    tmp = tempfile.mkdtemp()
    try:
        p0, p1 = os.path.join(tmp, "part0"), os.path.join(tmp, "part1")
        os.makedirs(p0); os.makedirs(p1)
        line0 = "SYSTEMS INITIALISING"
        n0 = int(fps * 1.8)
        for i in range(n0):
            t = i / (n0 - 1)
            frame(W, H, spin=t * 120, appear=ease(t * 1.4), pulse=0.3,
                  name=args.name, line=line0, chars=int(len(line0) * min(1, t * 1.6))
                  ).save(os.path.join(p0, "%03d.png" % i), optimize=True)
        n1 = fps * 2  # 2-second seamless loop
        for i in range(n1):
            t = i / n1
            frame(W, H, spin=120 + t * 120, appear=1.0, pulse=0.5 + 0.5 * math.sin(t * 2 * math.pi),
                  name=args.name, line="ONLINE  \u00B7  STANDING BY", chars=99
                  ).save(os.path.join(p1, "%03d.png" % i), optimize=True)
        with open(os.path.join(tmp, "desc.txt"), "w") as f:
            f.write("%d %d %d\np 1 0 part0\np 0 0 part1\n" % (W, H, fps))
        if os.path.exists(out):
            os.remove(out)
        with zipfile.ZipFile(out, "w", zipfile.ZIP_STORED) as z:
            z.write(os.path.join(tmp, "desc.txt"), "desc.txt")
            for part in ("part0", "part1"):
                for fn in sorted(os.listdir(os.path.join(tmp, part))):
                    z.write(os.path.join(tmp, part, fn), part + "/" + fn)
        print("Wrote", out, "%.1f MB" % (os.path.getsize(out) / 1e6))
    finally:
        shutil.rmtree(tmp)


if __name__ == "__main__":
    main()
