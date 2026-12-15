# Stage 4: load test of GET /search

```
date: 2026-12-15T05:36:47Z
cpu: Intel(R) Xeon(R) Processor @ 2.10GHz
logical cores: 4
memory: 16087 MiB
java: openjdk version "21.0.13.1" 2026-11-17
k6: k6 v1.5.0 (commit/7961cefa12, go1.25.5, linux/amd64)
note: server and k6 run on the same machine and share its cores
measure: 30s per run after a 10s warm-up; closed loop, no think time
```

| Cache | Users | Requests | QPS | p50 (ms) | p99 (ms) | max (ms) | Failed | Cache hit rate in window |
|---|---|---|---|---|---|---|---|---|
| on | 1 | 57043 | 1901 | 0.35 | 0.95 | 14.47 | 0.00% | 100.0% |
| on | 10 | 254350 | 8478 | 0.83 | 4.25 | 14.48 | 0.00% | 100.0% |
| on | 50 | 326964 | 10898 | 3.54 | 17.02 | 65.03 | 0.00% | 100.0% |
| off | 1 | 19456 | 649 | 1.32 | 3.03 | 25.60 | 0.00% | n/a (off) |
| off | 10 | 72820 | 2426 | 3.36 | 12.35 | 26.23 | 0.00% | n/a (off) |
| off | 50 | 85640 | 2854 | 14.03 | 60.52 | 195.37 | 0.00% | n/a (off) |

Workload note: each request picks one of the 300 SciFact test queries at random, so after warm-up every
query is already cached (100% hit rate). "Cache on" is therefore the best case for repeated queries, not a
realistic traffic mix; "cache off" is the cost of a real BM25 search plus highlighting.
