#!/usr/bin/env python3
"""Запуск этапов 0–7 через общий CLI и запись измерений в CSV."""
import argparse
import csv
from pathlib import Path
import platform
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
WITHDRAW = ("withdraw-v0", "withdraw-v1", "withdraw-v2", "transfer")
OVERDRAFT = "OVERDRAFT balance=-100 results=true,true"
DEADLOCK = "DEADLOCK held={a:A, b:B}"


def run(*args):
    print("./lab2", *args, flush=True)
    return subprocess.check_output(
        [ROOT / "lab2", *map(str, args)], cwd=ROOT, text=True
    ).rstrip()


def check(actual, expected):
    if actual != expected:
        raise ValueError(f"Получено {actual!r}, ожидалось {expected!r}")


def schedules(quick):
    rows = []
    replays = set()

    def single(target, method, arg, trace, outcome, log=None):
        args = [arg] if arg != "" else []
        output = run(target, method, *args, "log").splitlines()
        check(output[-1], f"schedule {trace} -> {outcome}")
        if log is not None:
            check(output[:-1], ["  " + op for op in log])
        rows.append((target, method, arg, 1, int(outcome != "ok"), trace, outcome, "", "", ""))

    def replay(target, trace, outcome, log=None):
        if (target, trace) not in replays:
            single(target, "replay", trace, trace, outcome, log)
            replays.add((target, trace))

    single("withdraw-v0", "first", "", "AAAB", "ok", [
        "A  balance -> 100", "A  window", "A  balance -> 100", "A  balance = 0",
        "B  balance -> 0", "B  window"])
    single("withdraw-v1", "first", "", "AAAABB", "ok", [
        "A  lock mu", "A  unlock mu", "A  window", "A  lock mu", "A  unlock mu",
        "B  lock mu", "B  unlock mu", "B  window"])
    single("transfer", "first", "", "AAAABBBB", "ok")
    replay("transfer", "AB", DEADLOCK, ["A  lock a", "A  window", "B  lock b", "B  window"])

    count = 20 if quick else 1000
    lines = run("withdraw-v1", "randoms", count).splitlines()
    failures, = re.fullmatch(rf"random: {count} seeds, (\d+) fail \([\d.]+%\)", lines[0]).groups()
    seed, trace, outcome = re.fullmatch(r"first failing seed (\d+): ([A-Z]+) -> (.+)", lines[1]).groups()
    check(lines[2], f"replay {trace}: same failure 10/10")
    check((seed, trace, outcome), ("0", "BBAABBAA", OVERDRAFT))
    if not quick:
        check(int(failures), 501)
    rows.append(("withdraw-v1", "randoms", count, count, failures, trace, outcome, "", seed, "10/10"))
    single("withdraw-v1", "random", seed, trace, outcome)
    replay("withdraw-v1", trace, outcome)

    def explore(target, k=None):
        method = "dfs" if k is None else "bounded"
        lines = run(target, method, *([] if k is None else [k])).splitlines()
        total, bad, seconds = re.fullmatch(
            r"explored (\d+) schedules, (\d+) fail  \(([\d.]+) s\)", lines[0]).groups()
        trace, outcome = "", ""
        if int(bad):
            trace, outcome = re.fullmatch(r"first failing: ([A-Z]+) -> (.+)", lines[1]).groups()
            replay(target, trace, outcome)
        rows.append((target, method, "" if k is None else k, total, bad, trace, outcome, seconds, "", ""))
        return int(total), int(bad)

    for target, expected in zip(WITHDRAW, [(20, 18), (6, 4), (2, 0), (6, 2)]):
        check(explore(target), expected)
        for k in range(3):
            explore(target, k)

    for variant in ("nostep3", "plain", "acqrel", "ok"):
        explore(f"collector-{variant}-1x1")
    if not quick:
        for n in (2, 3, 4):
            explore(f"collector-nostep3-1x{n}")
    for k in range(3 if quick else 4):
        explore("collector-nostep3-2x1", k)
    check(explore("collector-ok-2x1", 2), (1334, 0))
    return rows


def stress(quick):
    rows = []
    runs = 100 if quick else 10000
    for version, window in [("v1", "none"), ("v1", "yield"), ("v2", "none")]:
        for repeat in range(1, 2 if quick else 4):
            output = run("stress", runs, window, version)
            bad, = re.fullmatch(
                rf"stress {version.upper()}, window={window}: {runs} runs, (\d+) overdrafts \([\d.]+%\)",
                output).groups()
            if version == "v2":
                check(int(bad), 0)
            rows.append((version, window, repeat, runs, bad))
    return rows


def memory(quick):
    rows = []
    rounds, cells = (20, 100) if quick else (2000, 10000)
    cases = [(mode, rounds, cells) for mode in ("plain", "acqrel", "volatile")]
    cases.append(("naive", 200 if quick else 200000, 1))
    if not quick:
        cases.extend([("acqrel", 200000, 100), ("acqrel", 200, 100000)])
    for mode, rounds, cells in cases:
        for repeat in range(1, 2 if quick else 4):
            lines = run("ministress", mode, rounds, cells).splitlines()
            samples = rounds * cells
            check(lines[0], f"mode={mode} samples={samples:,}")
            hist = []
            for i, line in enumerate(lines[1:]):
                pair, count = re.fullmatch(r"\s*(\(\d,\d\))\s+([\d,]+)\s+.*", line).groups()
                check(pair, f"({i // 2},{i % 2})")
                hist.append(int(count.replace(",", "")))
            check((len(hist), sum(hist)), (4, samples))
            if mode == "volatile":
                check(hist[0], 0)
            rows.append((mode, rounds, cells, repeat, samples, *hist))
    return rows


def write_csv(path, header, rows):
    with path.open("w", newline="", encoding="utf-8") as file:
        writer = csv.writer(file, lineterminator="\n")
        writer.writerow(header.split())
        writer.writerows(rows)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--quick", action="store_true", help="короткая самопроверка")
    parser.add_argument("--out", type=Path, help="каталог для результатов")
    args = parser.parse_args()
    dest = args.out or ROOT / ("out/quick" if args.quick else "results")
    dest.mkdir(parents=True, exist_ok=True)
    subprocess.run(["javac", "-d", "out", *sorted(ROOT.glob("src/lab2/*.java"))], cwd=ROOT, check=True)
    # Проверяем тот же запуск без аргументов, который открывается из IntelliJ IDEA.
    menu = subprocess.run([ROOT / "lab2"], input="2\n", text=True, capture_output=True, check=True)
    check(menu.stdout.splitlines()[-1], "schedule AB -> " + DEADLOCK)
    with tempfile.TemporaryDirectory(dir=dest) as tmp:
        tmp = Path(tmp)
        write_csv(tmp / "stress.csv", "version window repeat runs overdrafts", stress(args.quick))
        write_csv(tmp / "schedules.csv", "target command arg runs failures trace outcome seconds first_seed replay",
                  schedules(args.quick))
        write_csv(tmp / "memory.csv", "mode rounds cells repeat samples r00 r01 r10 r11", memory(args.quick))
        java = subprocess.run(["java", "-version"], stderr=subprocess.STDOUT, stdout=subprocess.PIPE,
                              text=True, check=True).stdout
        javac = subprocess.check_output(["javac", "-version"], text=True)
        (tmp / "environment.txt").write_text(
            f"{'quick' if args.quick else 'full'}\n{platform.platform()}\n{java}{javac}", encoding="utf-8")
        for path in tmp.iterdir():
            path.replace(dest / path.name)
    print(f"Самопроверки пройдены. Результаты в {dest}")


if __name__ == "__main__":
    main()
