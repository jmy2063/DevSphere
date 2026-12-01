#!/usr/bin/env bash
# Change-risk gate for a Git checkout. Needs a JDK 17+ and git.
#   ./risk-gate.sh <base-ref> [project-dir] [gate options...]
# Example: ./risk-gate.sh origin/main ../my-service --require-tests --out gate.md
set -euo pipefail
if [ $# -lt 1 ]; then
  echo "Usage: $0 <base-ref> [project-dir] [--scope S] [--fail-on LEVEL] [--require-tests] [--max-apis N] [--strict] [--out FILE]" >&2
  exit 2
fi
ROOT="$(cd "$(dirname "$0")" && pwd)"
# Java reads file names with the locale's charset; a plain C/POSIX locale cannot open non-ASCII names.
if [ "$(locale charmap 2>/dev/null)" != "UTF-8" ]; then export LC_ALL=C.UTF-8; fi
BASE="$1"; shift
PROJECT="."
if [ $# -gt 0 ] && [ "${1#--}" = "$1" ]; then PROJECT="$1"; shift; fi
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT
SRC="$ROOT/backend/src/main/java/com/devsphere/ax"
command -v javac >/dev/null 2>&1 || { echo 'ERROR: javac (JDK 17+) is required.' >&2; exit 2; }
javac --release 17 -encoding UTF-8 -d "$OUT" \
  "$SRC"/model/*.java "$SRC"/analyzer/JavaStaticAnalyzer.java "$SRC"/graph/SoftwareGraph.java \
  "$SRC"/graph/GraphBuilder.java "$SRC"/risk/RiskScoreCalculator.java "$SRC"/impact/ImpactAnalyzer.java \
  "$SRC"/insight/*.java "$SRC"/util/FileTrees.java "$SRC"/gate/*.java "$ROOT"/tools/RiskGateCli.java || exit 2
set +e
java -Dfile.encoding=UTF-8 -cp "$OUT" RiskGateCli --base "$BASE" --project "$PROJECT" "$@"
status=$?
exit $status
