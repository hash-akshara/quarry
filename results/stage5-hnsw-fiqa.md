# Stage 5d: HNSW vs exact vector search

```
date: 2026-12-15T06:05:36.639303027Z
cpu: Intel(R) Xeon(R) Processor @ 2.10GHz
logical cores: 4
jvm max heap: 3420 MiB
os: Linux 6.18.44-fc-v1782 (amd64)
java: OpenJDK 64-Bit Server VM 21.0.13.1
dataset: data/fiqa, 57638 vectors x 384 (all-MiniLM-L6-v2:onnx:mean:l2:max256)
queries: 648 (test split), k=10, single thread
recall@10 = overlap with exact top-10; nDCG@10 uses the dataset's relevance labels
latency = vector search only (query embedding excluded), after one warm-up pass
```

| Method | M | efConstruction | efSearch | Build (s) | Graph file | Recall@10 | nDCG@10 | p50 (ms) | p99 (ms) | QPS (1 thread) |
|---|---|---|---|---|---|---|---|---|---|---|
| exact | - | - | - | - | - | 1.0000 | 0.3687 | 32.549 | 36.479 | 31 |
| hnsw | 8 | 200 | 10 | 89.0 | 3.7 MB | 0.7640 | 0.3113 | 0.155 | 0.272 | 6179 |
| hnsw | 8 | 200 | 20 | 89.0 | 3.7 MB | 0.8631 | 0.3365 | 0.230 | 0.378 | 4229 |
| hnsw | 8 | 200 | 40 | 89.0 | 3.7 MB | 0.9343 | 0.3538 | 0.364 | 0.572 | 2714 |
| hnsw | 8 | 200 | 80 | 89.0 | 3.7 MB | 0.9716 | 0.3579 | 0.643 | 0.920 | 1556 |
| hnsw | 8 | 200 | 160 | 89.0 | 3.7 MB | 0.9895 | 0.3631 | 1.110 | 1.523 | 902 |
| hnsw | 8 | 200 | 320 | 89.0 | 3.7 MB | 0.9969 | 0.3672 | 1.915 | 3.118 | 511 |
| hnsw | 16 | 200 | 10 | 166.0 | 6.6 MB | 0.8735 | 0.3529 | 0.231 | 0.425 | 4140 |
| hnsw | 16 | 200 | 20 | 166.0 | 6.6 MB | 0.9449 | 0.3606 | 0.346 | 0.907 | 2680 |
| hnsw | 16 | 200 | 40 | 166.0 | 6.6 MB | 0.9789 | 0.3622 | 0.560 | 0.916 | 1754 |
| hnsw | 16 | 200 | 80 | 166.0 | 6.6 MB | 0.9934 | 0.3657 | 1.026 | 1.472 | 967 |
| hnsw | 16 | 200 | 160 | 166.0 | 6.6 MB | 0.9986 | 0.3689 | 2.022 | 2.910 | 491 |
| hnsw | 16 | 200 | 320 | 166.0 | 6.6 MB | 0.9994 | 0.3687 | 3.245 | 5.039 | 303 |
| hnsw | 32 | 200 | 10 | 322.3 | 12.5 MB | 0.9375 | 0.3581 | 0.395 | 0.691 | 2472 |
| hnsw | 32 | 200 | 20 | 322.3 | 12.5 MB | 0.9730 | 0.3579 | 0.580 | 0.919 | 1704 |
| hnsw | 32 | 200 | 40 | 322.3 | 12.5 MB | 0.9927 | 0.3626 | 0.930 | 1.515 | 1065 |
| hnsw | 32 | 200 | 80 | 322.3 | 12.5 MB | 0.9974 | 0.3666 | 1.393 | 2.272 | 708 |
| hnsw | 32 | 200 | 160 | 322.3 | 12.5 MB | 0.9995 | 0.3687 | 2.530 | 4.577 | 381 |
| hnsw | 32 | 200 | 320 | 322.3 | 12.5 MB | 0.9997 | 0.3687 | 4.182 | 7.260 | 231 |

Vector file: 89.0 MB.

Sanity check: exact search nDCG@10 on FiQA test is 0.3687; the MTEB result published with all-MiniLM-L6-v2 is
36.867 (FiQA2018). Graph build is single-threaded.
