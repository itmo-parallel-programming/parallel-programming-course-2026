#!/usr/bin/env bash
# Airline mock (Java) on 127.0.0.1:7700. Leave it running in a separate terminal.
#   ./run-mock.sh [--port 7700] [--airlines ../data/airlines.conf]
set -euo pipefail
cd "$(dirname "$0")"
OUT=mock/out
if [ ! -f "$OUT/.built" ] || [ -n "$(find src -name '*.java' -newer "$OUT/.built" -print -quit)" ]; then
  mkdir -p "$OUT"
  javac --release 21 -sourcepath src -d "$OUT" src/lab3mock/Mock.java
  touch "$OUT/.built"
fi
exec java -Xmx3g -cp $OUT lab3mock.Mock --schedule ../data/schedule.bin --airlines ../data/airlines.conf "$@"
