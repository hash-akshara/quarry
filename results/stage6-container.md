# Stage 6: Docker container checks

```
date: 2026-12-15
host: Intel(R) Xeon(R) Processor @ 2.10GHz, 4 logical cores, 16 GB RAM; Docker 29.9.3
image: quarry:latest built from ./Dockerfile (810 MB on disk, 284 MB compressed content)
note: built in this sandbox with two extra lines that trust the sandbox's HTTPS proxy CA; otherwise identical
```

| Limits | Startup to /health | First query after start (keyword / vector / hybrid) | Memory after 600 queries (300 keyword + 300 hybrid) | OOM killed |
|---|---|---|---|---|
| 512 MB, 1 CPU | 13 s | 46.9 / 72.7 / 201.6 ms | 414.4 MiB | no |
| 1 GB, 1 CPU | 11 s | 12.1 / 84.2 / 113.3 ms | 354.1 MiB | no |

At 512 MB and 0.1 CPU (the CPU share of some free hosts): startup 129 s; after 10 warm-up queries,
30 uncached keyword queries had median 198 ms (max 396 ms) and 30 uncached hybrid queries median 949 ms
(max 3,400 ms) end to end from the client; memory 337.3 MiB.

First-query times include JIT warm-up. The image contains curl, so the HEALTHCHECK works.
