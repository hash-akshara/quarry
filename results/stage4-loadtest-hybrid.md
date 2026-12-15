# Stage 4: load test of GET /search

```
date: 2026-12-15T06:34:51Z
cpu: Intel(R) Xeon(R) Processor @ 2.10GHz
logical cores: 4
memory: 16087 MiB
java: openjdk version "21.0.13.1" 2026-11-17
k6: k6 v1.5.0 (commit/7961cefa12, go1.25.5, linux/amd64)
note: server and k6 run on the same machine and share its cores
mode: hybrid (BM25 + query embedding on CPU + exact cosine + RRF)
measure: 30s per run after a 10s warm-up; closed loop, no think time
```

| Cache | Users | Requests | QPS | p50 (ms) | p99 (ms) | max (ms) | Failed | Cache hit rate in window |
|---|---|---|---|---|---|---|---|---|
| on | 1 | 45001 | 1500 | 0.44 | 1.80 | 10.50 | 0.00% | 100.0% |
| on | 10 | 205156 | 6838 | 1.02 | 5.11 | 21.88 | 0.00% | 100.0% |
| on | 50 | 271302 | 9043 | 4.12 | 21.44 | 67.02 | 0.00% | 100.0% |
| off | 1 | 3086 | 103 | 8.38 | 24.22 | 41.74 | 0.00% | n/a (off) |
| off | 10 | 7372 | 246 | 39.09 | 79.97 | 107.65 | 0.00% | n/a (off) |
| off | 50 | 9024 | 300 | 157.27 | 360.68 | 615.65 | 0.00% | n/a (off) |

Workload note: same 300 SciFact test queries as the keyword run, so "cache on" is the best case (100% hits).
With the cache off, each request embeds the query with MiniLM on CPU; that dominates the cost.
