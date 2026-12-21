#!/usr/bin/env python3
"""Draws src/main/resources/ui/favicon.ico from the logo, src/main/resources/ui/mizoine.svg.

Run it after every change of the logo (LogoTest compares the two): python3 tools/favicon/favicon.py
Python's standard library only. It reads just what the logo uses: rounded squares, one colour or a linear gradient.
"""
import re
import struct
import zlib
from pathlib import Path

UI = Path(__file__).resolve().parents[2] / "src/main/resources/ui"
SIZES = (16, 32, 48)
SAMPLES = 8  # per pixel and direction, for smooth corners
CELLS = 5  # the logo is a grid of 5 x 5 cells


def numbers(attributes, *names):
    found = dict(re.findall(r'([\w-]+)="([^"]*)"', attributes))
    return [float(found.get(name, default)) for name, default in names]


def rgb(colour):
    return [int(colour[i:i + 2], 16) for i in (1, 3, 5)]


def read_logo(svg):
    gradients = {}
    for name, attributes, stops in re.findall(r'<linearGradient id="(\w+)"([^>]*)>(.*?)</linearGradient>', svg):
        line = numbers(attributes, ("x1", 0), ("y1", 0), ("x2", 1), ("y2", 0))
        gradients[f"url(#{name})"] = (line, *map(rgb, re.findall(r'stop-color="(#\w{6})"', stops)))
    squares = []
    for attributes in re.findall(r"<rect ([^>]*)/>", svg):
        x, y, size, radius = numbers(attributes, ("x", 0), ("y", 0), ("width", 0), ("rx", 0))
        squares.append((x, y, size, radius, re.search(r'fill="([^"]+)"', attributes)[1]))
    left, top, width, _ = map(float, re.search(r'viewBox="([^"]+)"', svg)[1].split())
    return left, top, width, squares, gradients


def colour_at(u, v, squares, gradients):
    """The logo's colour at a point, or None where it is empty."""
    for x, y, size, radius, fill in squares:
        if x <= u < x + size and y <= v < y + size:
            du = u - min(max(u, x + radius), x + size - radius)
            dv = v - min(max(v, y + radius), y + size - radius)
            if du * du + dv * dv > radius * radius:
                return None
            if fill not in gradients:
                return rgb(fill)
            (x1, y1, x2, y2), start, end = gradients[fill]
            dx, dy = x2 - x1, y2 - y1
            t = (((u - x) / size - x1) * dx + ((v - y) / size - y1) * dy) / (dx * dx + dy * dy)
            t = min(max(t, 0), 1)
            return [a + (b - a) * t for a, b in zip(start, end)]
    return None


def draw(size, logo):
    """RGBA rows. Whole pixels per cell, so the small sizes stay sharp; what is left over is a transparent border."""
    left, top, width, squares, gradients = logo
    drawn = size // CELLS * CELLS
    border = (size - drawn) // 2
    rows = []
    for j in range(size):
        row = bytearray()
        for i in range(size):
            hits = []
            for b in range(SAMPLES):
                for a in range(SAMPLES):
                    u = left + (i - border + (a + 0.5) / SAMPLES) * width / drawn
                    v = top + (j - border + (b + 0.5) / SAMPLES) * width / drawn
                    colour = colour_at(u, v, squares, gradients)
                    if colour:
                        hits.append(colour)
            row += bytes(round(sum(c[n] for c in hits) / len(hits)) for n in range(3)) if hits else bytes(3)
            row.append(round(255 * len(hits) / SAMPLES ** 2))
        rows.append(bytes(row))
    return rows


def png(rows):
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    size = len(rows)
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(b"".join(b"\0" + row for row in rows), 9)) + chunk(b"IEND", b""))


def ico(pictures):
    """An icon file: the directory, then each picture as PNG."""
    offset = 6 + 16 * len(pictures)
    directory, data = struct.pack("<HHH", 0, 1, len(pictures)), b""
    for size, picture in pictures:
        directory += struct.pack("<BBBBHHII", size, size, 0, 0, 1, 32, len(picture), offset + len(data))
        data += picture
    return directory + data


if __name__ == "__main__":
    logo = read_logo((UI / "mizoine.svg").read_text(encoding="utf-8"))
    (UI / "favicon.ico").write_bytes(ico([(size, png(draw(size, logo))) for size in SIZES]))
