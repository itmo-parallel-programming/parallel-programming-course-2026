"""Замеры штатного стенда. Печатает CSV в stdout."""
import csv
from pathlib import Path
import re
import subprocess
import sys
from time import perf_counter


def measure(writer, level, partitions, run):
    runner = Path(__file__).resolve().parents[1] / 'run.sh'
    command = [str(runner), '--seed', '404', '--map-workers', '4',
               '--level', str(level), '--partitions', str(partitions)]
    start = perf_counter()
    result = subprocess.run(command, stdout=subprocess.PIPE, text=True, check=True)
    elapsed = perf_counter() - start
    shuffle = re.search(r'\bshuffle=(\d+)', result.stdout)
    if shuffle is None:
        raise ValueError(f'В выводе стенда отсутствует число записей shuffle: {result.stdout}')
    writer.writerow([level, partitions, run, f'{elapsed:.4f}', shuffle[1]])


if __name__ == '__main__':
    writer = csv.writer(sys.stdout, lineterminator='\n')
    writer.writerow(['level', 'partitions', 'run', 'seconds', 'shuffle'])
    for run in range(1, 4):
        for partitions in (1, 2, 4, 8):
            for level in (1, 2):
                measure(writer, level, partitions, run)
    measure(writer, 4, 4, 1)
