#!/usr/bin/env bash
# Runs the k6 load test at 1, 10 and 50 users with the cache on and off.
# For every run: start a fresh server, warm up (JIT + cache fill) at the same
# concurrency, then measure. Raw k6 summaries and /stats snapshots go to
# results/stage4-loadtest/, and a table to results/stage4-loadtest.md.
#
# usage: loadtest/run.sh [jar] [measure-duration] [warmup-duration] [mode]
set -euo pipefail
export K6_NO_USAGE_REPORT=true
cd "$(dirname "$0")/.."

JAR=${1:-target/quarry-0.1.0-SNAPSHOT.jar}
DURATION=${2:-30s}
WARMUP=${3:-10s}
MODE=${4:-keyword}
PORT=${PORT:-8089}
OUT=results/stage4-loadtest${MODE:+-$MODE}
[ "$MODE" = keyword ] && OUT=results/stage4-loadtest
mkdir -p "$OUT"

python3 -I -c '
import json, sys
ids = {l.split("\t")[0] for l in open("data/scifact/qrels/test.tsv").read().splitlines()[1:] if l}
qs = [json.loads(l) for l in open("data/scifact/queries.jsonl")]
json.dump([q["text"] for q in qs if q["_id"] in ids], open("loadtest/queries.json", "w"))
'

{
  echo "date: $(date -u +%FT%TZ)"
  echo "cpu: $(grep -m1 'model name' /proc/cpuinfo | cut -d: -f2 | xargs)"
  echo "logical cores: $(nproc)"
  echo "memory: $(free -m | awk '/Mem:/ {print $2}') MiB"
  echo "java: $(java -version 2>&1 | grep -v 'Picked up' | head -1)"
  echo "k6: $(k6 version | head -1)"
  echo "note: server and k6 run on the same machine and share its cores"
  echo "mode: $MODE"
  echo "measure: $DURATION per run after a $WARMUP warm-up; closed loop, no think time"
} > "$OUT/hardware.txt"

for cache in on off; do
  for vus in 1 10 50; do
    enabled=$([ "$cache" = on ] && echo true || echo false)
    QUARRY_CACHE_ENABLED=$enabled SERVER_PORT=$PORT java -jar "$JAR" > "$OUT/server-$cache-$vus.log" 2>&1 &
    pid=$!
    for _ in $(seq 1 120); do curl -sf "localhost:$PORT/health" > /dev/null && break; sleep 0.5; done
    k6 run -q -e BASE="http://localhost:$PORT" -e VUS=$vus -e DURATION=$WARMUP -e MODE=$MODE loadtest/search.js > /dev/null
    curl -s "localhost:$PORT/stats" > "$OUT/stats-before-$cache-$vus.json"
    k6 run -q -e BASE="http://localhost:$PORT" -e VUS=$vus -e DURATION=$DURATION -e MODE=$MODE \
      --summary-export "$OUT/k6-$cache-$vus.json" loadtest/search.js > "$OUT/k6-$cache-$vus.txt" 2>&1
    curl -s "localhost:$PORT/stats" > "$OUT/stats-after-$cache-$vus.json"
    kill $pid; wait $pid 2>/dev/null || true
    echo "done: cache=$cache users=$vus"
  done
done

python3 -I loadtest/summarize.py "$OUT" > "$OUT.md"
cat "$OUT.md"
