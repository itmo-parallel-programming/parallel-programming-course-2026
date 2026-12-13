#!/usr/bin/env python3
"""Строит SVG-график «млн оп/сек от числа потоков» из throughput.csv без внешних зависимостей."""
import csv
import math
import sys
from collections import defaultdict
from html import escape

CLASS_NAMES = {
    "single-thread": "SingleThreadCollector",
    "empty-lock": "EmptyLockCollector",
    "synchronized": "SynchronizedCollector",
    "striped-lock": "StripedLockCollector",
    "thread-local": "ThreadLocalCollector",
    "double-buffer": "DoubleBufferCollector",
    "double-buffer-no-recheck": "NoRecheckDoubleBufferCollector",
}
COLORS = ["#7f7f7f", "#d62728", "#ff7f0e", "#9467bd", "#2ca02c", "#1f77b4", "#983e64"]

W, PLOT_HEIGHT = 860, 420
LEFT, RIGHT, TOP = 70, 30, 50
LEGEND_ROW_HEIGHT = 24
# Лог-шкала: иначе кривые локов (единицы-десятки) сливаются с нулём рядом с thread-local (~1000).
TICKS = [1, 2, 5, 10, 20, 50, 100, 200, 500, 1000, 2000, 5000, 10000]


def main(src, dst):
    series = defaultdict(list)
    with open(src) as f:
        for row in csv.DictReader(f):
            series[row["collector"]].append((int(row["threads"]), float(row["mops"])))

    threads = sorted({t for pts in series.values() for t, _ in pts})
    all_m = [m for pts in series.values() for _, m in pts]
    ticks = [t for t in TICKS if min(all_m) / 2 <= t <= max(all_m) * 2]
    lo, hi = math.log10(ticks[0]), math.log10(ticks[-1])

    pw, ph = W - LEFT - RIGHT, PLOT_HEIGHT
    legend_top = TOP + ph + 85
    legend_rows = (len(series) + 1) // 2
    height = legend_top + legend_rows * LEGEND_ROW_HEIGHT
    # Ось X категориальная: точки 1, 2, 4, 8, ... на равных расстояниях.
    xs = {t: LEFT + (i + 0.5) * pw / len(threads) for i, t in enumerate(threads)}
    def y(v):
        return TOP + ph - (math.log10(v) - lo) / (hi - lo) * ph

    out = [
        f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{height}" viewBox="0 0 {W} {height}" '
        'font-family="Helvetica, Arial, sans-serif" font-size="13">',
        f'<rect width="{W}" height="{height}" fill="white"/>',
        f'<text x="{LEFT}" y="28" font-size="16" font-weight="bold">Пропускная способность record(), млн оп/сек (лог. шкала)</text>',
    ]
    for v in ticks:
        yy = y(v)
        out.append(f'<line x1="{LEFT}" x2="{LEFT + pw}" y1="{yy:.1f}" y2="{yy:.1f}" stroke="#e5e5e5"/>')
        out.append(f'<text x="{LEFT - 8}" y="{yy + 4:.1f}" text-anchor="end" fill="#555">{v:g}</text>')
    for t, xx in xs.items():
        out.append(f'<text x="{xx:.1f}" y="{TOP + ph + 22}" text-anchor="middle" fill="#555">{t}</text>')
    out.append(f'<text x="{LEFT + pw / 2}" y="{TOP + ph + 46}" text-anchor="middle">Число потоков T</text>')
    out.append(f'<line x1="{LEFT}" x2="{LEFT + pw}" y1="{TOP + ph}" y2="{TOP + ph}" stroke="#333"/>')

    for i, (name, measurements) in enumerate(series.items()):
        color = COLORS[i % len(COLORS)]
        dash = ' stroke-dasharray="6 4"' if name == "double-buffer-no-recheck" else ""
        pts = sorted(measurements)
        path = " ".join(f"{xs[t]:.1f},{y(m):.1f}" for t, m in pts)
        if len(pts) > 1:
            out.append(f'<polyline points="{path}" fill="none" stroke="{color}" stroke-width="2.5"{dash}/>')
        for t, m in pts:
            out.append(f'<circle cx="{xs[t]:.1f}" cy="{y(m):.1f}" r="4" fill="{color}"><title>{m:.1f}</title></circle>')
        # Легенда под графиком в две колонки.
        ly = legend_top + (i // 2) * LEGEND_ROW_HEIGHT
        lx = LEFT + (i % 2) * 360
        if len(pts) == 1:
            out.append(f'<circle cx="{lx + 12}" cy="{ly}" r="4" fill="{color}"/>')
        else:
            out.append(f'<line x1="{lx}" x2="{lx + 24}" y1="{ly}" y2="{ly}" stroke="{color}" stroke-width="3"{dash}/>')
        out.append(f'<text x="{lx + 32}" y="{ly + 4}">{escape(CLASS_NAMES.get(name, name))}</text>')

    out.append("</svg>")
    with open(dst, "w") as f:
        f.write("\n".join(out))


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
