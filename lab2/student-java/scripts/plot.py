#!/usr/bin/env python3
"""Построить графики рядом с schedules.csv. Нужна только стандартная библиотека."""
import argparse
import csv
from itertools import groupby
from math import ceil, log10
from pathlib import Path
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
# Цвет обозначает реализацию Strategy. Параметры каждого запуска указаны в легенде.
STYLES = {
    "first": ("FirstAlive", "#21645b"),
    "replay": ("Replay", "#884678"),
    "random": ("RandomPick", "#a14c20"),
    "randoms": ("RandomPick", "#a14c20"),
    "bounded": ("Dfs", "#236aa1"),
    "dfs": ("Dfs", "#236aa1"),
}


def label(row):
    cmd, arg = row["command"], row["arg"]
    name, color = STYLES[cmd]
    if cmd == "dfs":
        return f"{name} (без лимита)", color
    if cmd == "bounded":
        return f"{name} (K={arg})", color
    if cmd == "randoms":
        return f"{name} (seed 0…{int(arg) - 1})", color
    if cmd == "random":
        return f"{name} (seed={arg})", color
    if cmd == "replay":
        return f"{name} ({arg})", color
    return name, color


def draw(path, rows, title, description):
    # Строки одного сценария идут вместе, внутри сначала меньшие K, затем полный DFS.
    order = list(dict.fromkeys(r["target"] for r in rows))
    rows = sorted(rows, key=lambda r: (order.index(r["target"]), list(STYLES).index(r["command"]),
                                       int(r["arg"]) if r["command"] == "bounded" else 0))
    cols = (("runs", "Прогонов", 292), ("failures", "С ошибкой", 670))
    plot_width = 238
    maximum = max(int(r[key]) for r in rows for key, _, _ in cols)

    def width(value):
        return plot_width * log10(1 + value) / log10(1 + max(1, maximum))

    height = 133 + len(rows) * 24 + len(order) * 32
    svg = ET.Element("svg", xmlns="http://www.w3.org/2000/svg", viewBox=f"0 0 1000 {height}",
                     width="1000", height=str(height), role="img", attrib={"aria-labelledby": "title desc"})
    ET.SubElement(svg, "title", id="title").text = title
    ET.SubElement(svg, "desc", id="desc").text = description

    def element(tag, **attrs):
        return ET.SubElement(svg, tag, {k: str(v) for k, v in attrs.items()})

    def text(x, y, value, size=14, bold=False, align="start"):
        node = element("text", x=x, y=y, fill="#192d3d", **{"font-family": "system-ui, sans-serif",
                       "font-size": size, "font-weight": 650 if bold else 400, "text-anchor": align})
        node.text = str(value)

    element("rect", width=1000, height=height, fill="white")
    text(18, 30, title, 23, True)
    text(18, 55, description)
    text(18, 85, "Стратегия и параметры", 14, True)
    for _, caption, x in cols:
        text(x, 85, caption, 14, True)
        ticks = [0] + [10 ** i for i in range(ceil(log10(max(1, maximum))) + 1) if 10 ** i <= maximum]
        for tick in ticks:
            pos = x + width(tick)
            text(pos, 106, tick, 11, align="middle")
            element("line", x1=pos, x2=pos, y1=111, y2=height - 13, stroke="#dbe3e9")
    y = 116
    for target, group in groupby(rows, key=lambda r: r["target"]):
        element("rect", x=8, y=y, width=984, height=25, rx=4, fill="#eaf0f4")
        text(18, y + 18, target, 14, True)
        y += 32
        for row in group:
            name, color = label(row)
            element("rect", x=18, y=y + 4, width=10, height=10, rx=2, fill=color)
            text(38, y + 14, name)
            for key, _, x in cols:
                value = int(row[key])
                element("rect", x=x, y=y + 3, width=f"{width(value):.3f}", height=12, rx=2, fill=color)
                text(x + plot_width + 58, y + 14, value, align="end")
            y += 24
    ET.indent(svg)
    ET.ElementTree(svg).write(path, encoding="utf-8", xml_declaration=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", nargs="?", type=Path, default=ROOT / "results")
    directory = parser.parse_args().directory
    with (directory / "schedules.csv").open(newline="", encoding="utf-8") as file:
        rows = list(csv.DictReader(file))
    draw(directory / "strategies.svg", [r for r in rows if r["target"] == "withdraw-v1"],
         "Списание в двух критических секциях",
         "Каждая строка — отдельный запуск команды. Разные seed могут дать одну трассу. Длина полосы ∝ log₁₀(1 + число).")
    draw(directory / "dfs.svg", [r for r in rows if r["command"] in ("bounded", "dfs")],
         "Сколько расписаний обходит Dfs и сколько приводят к ошибке",
         "Один прогон соответствует одному листу дерева. Длина полосы ∝ log₁₀(1 + число). Числа справа — точные.")


if __name__ == "__main__":
    main()
