"""Строит графики по результатам benchmark.py в каталоге отчёта."""
import csv
from collections import defaultdict
from pathlib import Path
from statistics import mean

import matplotlib.pyplot as plt
from matplotlib.ticker import MultipleLocator


REPORT = Path(__file__).resolve().parent
PARTITIONS = (1, 2, 4, 8)
LEVELS = {
    1: ('По заказам', '#245689', 'o', '-'),
    2: ('Combiner', '#08776d', 's', '-'),
    3: ('DLQ', '#81459f', 'D', '--'),
    4: ('Повторы', '#b34b18', '^', '-.'),
}


def read_measurements():
    times = defaultdict(list)
    traffic = defaultdict(set)
    with (REPORT / 'measurements.csv').open(encoding='utf-8', newline='') as source:
        for row in csv.DictReader(source):
            level = int(row['level'])
            partitions = int(row['partitions'])
            times[level, partitions].append(float(row['seconds']) * 1000)
            if partitions == 4:
                traffic[level].add(int(row['shuffle']))

    averages = {}
    counts = []
    for level in LEVELS:
        if any(len(times[level, p]) != 3 for p in PARTITIONS) or len(traffic[level]) != 1:
            raise ValueError(f'Проверьте замеры и число записей shuffle для уровня {level}')
        averages[level] = [mean(times[level, p]) for p in PARTITIONS]
        counts.append(next(iter(traffic[level])))
    return averages, counts


def scalability(averages):
    figure, (overview, detail) = plt.subplots(1, 2, figsize=(10, 4.5), layout='constrained')
    for level, (name, color, marker, style) in LEVELS.items():
        for axis in (overview, detail):
            if axis is detail and level == 1:
                continue
            axis.plot(PARTITIONS, averages[level], color=color, marker=marker, linestyle=style,
                      linewidth=2, markersize=7, label=f'{level} · {name}')
    for axis in (overview, detail):
        axis.set_xticks(PARTITIONS)
        axis.set_xlabel('Число партиций')
        axis.set_ylabel('Среднее время, мс')
        axis.margins(x=0.07, y=0.12)
    overview.set_ylim(bottom=0)
    overview.set_title('Все уровни')
    detail.set_title('Уровни 2–4 крупнее')
    overview.legend(loc='center', frameon=True, ncol=2)
    figure.savefig(REPORT / 'scalability.png')
    plt.close(figure)


def shuffle(counts):
    def format_count(value, position=None):
        return f'{value:,.0f}'.replace(',', '\u202f')

    figure, axis = plt.subplots(figsize=(8, 3.8), layout='constrained')
    bars = axis.bar(list(LEVELS), counts, width=0.58, color=[style[1] for style in LEVELS.values()])
    axis.set_xticks(list(LEVELS), [f'Уровень {level}\n{style[0]}' for level, style in LEVELS.items()])
    axis.set_ylabel('Записи в shuffle')
    axis.set_ylim(0, max(counts) * 1.15)
    axis.yaxis.set_major_locator(MultipleLocator(10000))
    axis.yaxis.set_major_formatter(format_count)
    labels = [format_count(count) for count in counts]
    axis.bar_label(bars, labels=labels, padding=5, fontweight='bold')
    figure.savefig(REPORT / 'shuffle.png')
    plt.close(figure)


if __name__ == '__main__':
    plt.rcParams.update({
        'font.size': 11, 'savefig.dpi': 160, 'axes.spines.top': False, 'axes.spines.right': False,
        'axes.spines.left': False, 'axes.spines.bottom': False, 'axes.grid': True, 'axes.grid.axis': 'y',
        'axes.axisbelow': True, 'grid.color': '#dce2e5', 'xtick.major.size': 0, 'ytick.major.size': 0,
    })
    averages, counts = read_measurements()
    scalability(averages)
    shuffle(counts)
