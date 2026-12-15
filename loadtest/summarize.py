"""Builds the markdown results table from raw k6 summaries and /stats snapshots."""
import json
import os
import sys

out = sys.argv[1]
print("# Stage 4: load test of GET /search\n")
print("```")
print(open(os.path.join(out, "hardware.txt")).read().strip())
print("```\n")
print("| Cache | Users | Requests | QPS | p50 (ms) | p99 (ms) | max (ms) | Failed | Cache hit rate in window |")
print("|---|---|---|---|---|---|---|---|---|")
for cache in ("on", "off"):
    for vus in (1, 10, 50):
        k6 = json.load(open(os.path.join(out, f"k6-{cache}-{vus}.json")))["metrics"]
        d = k6["http_req_duration"]
        before = json.load(open(os.path.join(out, f"stats-before-{cache}-{vus}.json")))["cache"]
        after = json.load(open(os.path.join(out, f"stats-after-{cache}-{vus}.json")))["cache"]
        hits = after["hits"] - before["hits"]
        misses = after["misses"] - before["misses"]
        rate = "n/a (off)" if not after["enabled"] else f"{hits / (hits + misses):.1%}" if hits + misses else "-"
        failed = k6["http_req_failed"]["value"]
        print(f"| {cache} | {vus} | {k6['http_reqs']['count']} | {k6['http_reqs']['rate']:.0f} | "
              f"{d['med']:.2f} | {d['p(99)']:.2f} | {d['max']:.2f} | {failed:.2%} | {rate} |")
