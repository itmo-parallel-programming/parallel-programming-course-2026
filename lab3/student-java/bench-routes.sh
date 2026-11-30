#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
javac --release 21 -cp out -d out tools/RouteBenchmark.java
exec java -cp out lab3.RouteBenchmark
