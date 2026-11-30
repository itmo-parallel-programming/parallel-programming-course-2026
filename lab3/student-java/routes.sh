#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
exec java -cp out lab3.Stage1 "$@"
