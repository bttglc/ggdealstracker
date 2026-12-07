#!/usr/bin/env python3
"""Generates ggdealstracker's Android launcher icon in the Arcticons style: a thin white
price-tag outline on a transparent background (no adaptive-icon plate), matching Arcticons'
48x48 canvas and 1px stroke across all standard mipmap densities.

    python3 tools/icon.py
"""
import math
import pathlib
import struct
import zlib

ROOT = pathlib.Path(__file__).resolve().parent.parent
RES = ROOT / "app/src/main/res"

# Geometry on Arcticons' 48x48 canvas (symmetric around y = x, filling the 39x39 optical box).
STROKE = 1.0
CORNER_RADIUS = 3.2
VERTICES = [
    (4.5, 4.5),    # top-left
    (22.5, 4.5),   # top shoulder
    (43.5, 25.5),  # far-right tip
    (25.5, 43.5),  # bottom tip
    (4.5, 22.5),   # left shoulder
]
HOLE_CX, HOLE_CY, HOLE_R = 12.5, 12.5, 3.0

BUCKETS = [
    ("mipmap-mdpi", 48),
    ("mipmap-hdpi", 72),
    ("mipmap-xhdpi", 96),
    ("mipmap-xxhdpi", 144),
    ("mipmap-xxxhdpi", 192),
]


def build_rounded_polygon(verts, radius):
    """Returns (segments, arcs, svg_path) for a clockwise convex polygon with circular corners."""
    n = len(verts)
    corners = []
    for i in range(n):
        prev_v = verts[(i - 1) % n]
        v = verts[i]
        next_v = verts[(i + 1) % n]

        in_dx, in_dy = prev_v[0] - v[0], prev_v[1] - v[1]
        in_len = math.hypot(in_dx, in_dy)
        u_in = (in_dx / in_len, in_dy / in_len)

        out_dx, out_dy = next_v[0] - v[0], next_v[1] - v[1]
        out_len = math.hypot(out_dx, out_dy)
        u_out = (out_dx / out_len, out_dy / out_len)

        dot = max(-1.0, min(1.0, u_in[0] * u_out[0] + u_in[1] * u_out[1]))
        half_theta = math.acos(dot) / 2.0
        t = radius / math.tan(half_theta)
        t_in = (v[0] + t * u_in[0], v[1] + t * u_in[1])
        t_out = (v[0] + t * u_out[0], v[1] + t * u_out[1])

        bx, by = u_in[0] + u_out[0], u_in[1] + u_out[1]
        blen = math.hypot(bx, by)
        dist_center = radius / math.sin(half_theta)
        center = (v[0] + dist_center * bx / blen, v[1] + dist_center * by / blen)
        corners.append((t_in, t_out, center))

    segments = []
    arcs = []
    cmds = []
    for i in range(n):
        t_in, t_out, center = corners[i]
        next_t_in = corners[(i + 1) % n][0]
        if i == 0:
            cmds.append(f"M{t_in[0]:.3f},{t_in[1]:.3f}")
        else:
            cmds.append(f"L{t_in[0]:.3f},{t_in[1]:.3f}")
        cmds.append(f"A{radius:g},{radius:g} 0 0,1 {t_out[0]:.3f},{t_out[1]:.3f}")
        arcs.append((center, radius, t_in, t_out))
        segments.append((t_out, next_t_in))
    cmds.append("Z")
    return segments, arcs, " ".join(cmds)


SEGMENTS, ARCS, TAG_PATH = build_rounded_polygon(VERTICES, CORNER_RADIUS)

SVG = f"""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48" width="48" height="48">
  <g fill="none" stroke="#ffffff" stroke-width="{STROKE:g}" stroke-linecap="round" stroke-linejoin="round">
    <path d="{TAG_PATH}"/>
    <circle cx="{HOLE_CX:g}" cy="{HOLE_CY:g}" r="{HOLE_R:g}"/>
  </g>
</svg>
"""


def seg_dist(px, py, a, b):
    ax, ay = a
    bx, by = b
    vx, vy = bx - ax, by - ay
    wx, wy = px - ax, py - ay
    t = max(0.0, min(1.0, (wx * vx + wy * vy) / (vx * vx + vy * vy)))
    return math.hypot(px - (ax + t * vx), py - (ay + t * vy))


def arc_dist(px, py, center, radius, t_in, t_out):
    cx, cy = center
    rx, ry = px - cx, py - cy
    ax, ay = t_in[0] - cx, t_in[1] - cy
    bx, by = t_out[0] - cx, t_out[1] - cy
    # Clockwise arc in Y-down coordinates: point is in the wedge when cross(a, r) >= 0 and cross(r, b) >= 0.
    if ax * ry - ay * rx >= 0.0 and rx * by - ry * bx >= 0.0:
        return abs(math.hypot(rx, ry) - radius)
    return min(math.hypot(px - t_in[0], py - t_in[1]), math.hypot(px - t_out[0], py - t_out[1]))


def render_png(size):
    """Anti-aliased transparent RGBA PNG matching Arcticons' 48x48 canvas."""
    half_stroke = STROKE / 2.0
    aa = 48.0 / size  # 1 pixel in 48-unit canvas coordinates

    raw = bytearray()
    for y in range(size):
        raw.append(0)
        vy = (y + 0.5) * aa
        for x in range(size):
            vx = (x + 0.5) * aa
            d = abs(math.hypot(vx - HOLE_CX, vy - HOLE_CY) - HOLE_R)
            for a, b in SEGMENTS:
                sd = seg_dist(vx, vy, a, b)
                if sd < d:
                    d = sd
            for center, radius, t_in, t_out in ARCS:
                ad = arc_dist(vx, vy, center, radius, t_in, t_out)
                if ad < d:
                    d = ad
            cov = max(0.0, min(1.0, 0.5 - (d - half_stroke) / aa))
            alpha = int(round(cov * 255))
            if alpha:
                raw.extend((255, 255, 255, alpha))
            else:
                raw.extend((0, 0, 0, 0))

    def chunk(kind, body):
        return struct.pack(">I", len(body)) + kind + body + struct.pack(">I", zlib.crc32(kind + body) & 0xFFFFFFFF)

    header = struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(bytes(raw), 9)) + chunk(b"IEND", b"")


def main():
    (ROOT / "icon").mkdir(parents=True, exist_ok=True)
    (ROOT / "icon/ggdealstracker-arcticons.svg").write_text(SVG)
    for bucket, size in BUCKETS:
        (RES / bucket).mkdir(parents=True, exist_ok=True)
        (RES / bucket / "ic_launcher.png").write_bytes(render_png(size))
    print("wrote icon/ggdealstracker-arcticons.svg and transparent mipmap icons")


if __name__ == "__main__":
    main()
