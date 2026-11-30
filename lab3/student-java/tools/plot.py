"""Rebuild report figures from the recorded CSV files. Requires matplotlib."""
import csv
from pathlib import Path
from statistics import median

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt

report = Path(__file__).resolve().parents[1] / "report"
with (report / "routes.csv").open() as f:
    routes = list(csv.DictReader(f))
with (report / "prices.csv").open() as f:
    prices = list(csv.DictReader(f))

plt.rcParams.update({"font.size": 10, "axes.spines.top": False, "axes.spines.right": False})
colors = ["#146c94", "#ad5921", "#367751"]
modes = {"fixed": "Статическое деление", "forkjoin": "Fork/Join"}


def select(series, **filters):
    return [r for r in routes if r["series"] == series and
            all(r[k] == str(v) for k, v in filters.items())]


def latency(rows):
    return median(int(r["elapsed_ns"]) / 1e6 for r in rows)


def save(fig, name):
    fig.savefig(report / (name + ".png"), dpi=150, bbox_inches="tight")
    plt.close(fig)


def axis():
    fig, ax = plt.subplots(figsize=(6.3, 3.2), layout="constrained")
    ax.grid(axis="y", alpha=.2)
    return fig, ax


threads = sorted({int(row["threads"]) for row in select("scale")})
p = threads[-1] // 2
for query in (1, 2, 6, 16):
    fig, ax = axis()
    base = latency(select("scale", mode="sequential", query=query))
    ax.plot(threads, threads, "--", color="#777777", label="Идеальное ускорение", lw=1.2)
    for (mode, label), color in zip(modes.items(), colors):
        values = [base / latency(select("scale", mode=mode, threads=n, query=query)) for n in threads]
        ax.plot(threads, values, "o-", color=color, label=label)
    ax.set(xscale="log", yscale="log", xlabel="Потоки", ylabel="Ускорение, раз", title=f"Q{query}")
    ax.set_xticks(threads, labels=threads)
    ax.set_yticks([1, 2, 4, 8, 16, 20], labels=[1, 2, 4, 8, 16, 20])
    ax.minorticks_off()
    ax.legend(loc="upper left", frameon=False)
    save(fig, f"q{query}-speedup")

fig, ax = axis()
sizes = sorted({int(r["threshold"]) for r in select("threshold")})
ax.plot(sizes, [latency(select("threshold", threshold=n)) for n in sizes], "o-", color=colors[1])
ax.set(xscale="log", xlabel="Порог, первых рейсов на задачу", ylabel="Медиана, мс",
       title=f"Q1 · Fork/Join · {p} потоков")
ax.set_xticks(sizes, labels=sizes)
ax.minorticks_off()
save(fig, "threshold")

fig, axes = plt.subplots(1, 2, figsize=(8.4, 3.3), sharey=True, layout="constrained")
for (mode, label), color, ax in zip(modes.items(), colors, axes):
    records = select("work", mode=mode)
    middle = median({int(r["run"]): int(r["elapsed_ns"]) for r in records}.values())
    workers = [r for r in records if int(r["elapsed_ns"]) == middle]
    ax.bar([int(r["worker"]) for r in workers], [int(r["busy_ns"]) / 1e6 for r in workers], color=color)
    ax.set(title=label, xlabel="Рабочий поток", xticks=list(range(1, p + 1)))
    ax.grid(axis="y", alpha=.2)
axes[0].set_ylabel("Время обработки задач, мс")
save(fig, "workers")

labels = {"pool128": "Пул 128", "pool256": "Пул 256", "virtual": "Виртуальные потоки"}
for metric, ylabel, limit, name in [("p99ms", "p99, мс", 300, "p99"),
                                    ("answered_pct", "Ключи с ответом OK, %", 98, "answered")]:
    fig, ax = axis()
    ax.axhline(limit, color="#666666", ls="--", lw=1, label=f"Критерий {limit}")
    for (mode, label), color, marker in zip(labels.items(), colors, ["o", "s", "^"]):
        rows = [r for r in prices if r["mode"] == mode]
        x = [int(r["rate"]) for r in rows]
        y = [float(r[metric]) for r in rows]
        ax.plot(x, y, marker=marker, color=color, label=label, fillstyle="none")
        for r in rows:
            if r["verdict"] == "fails":
                ax.scatter(int(r["rate"]), float(r[metric]), marker="x", s=70, color=color)
    ax.set(xscale="log", xlabel="Частота, поисков/с (× — первая точка fails)", ylabel=ylabel)
    ticks = sorted({int(r["rate"]) for r in prices})
    ax.set_xticks(ticks, labels=ticks, rotation=35)
    ax.minorticks_off()
    ax.legend(frameon=False, loc="lower left", bbox_to_anchor=(0, 1.01), ncols=2, borderaxespad=0)
    save(fig, name)
