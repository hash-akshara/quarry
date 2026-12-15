# Stage 5c: keyword vs vector vs hybrid

```
date: 2026-12-15T05:47:55.218530436Z
cpu: Intel(R) Xeon(R) Processor @ 2.10GHz
logical cores: 4
jvm max heap: 3420 MiB
os: Linux 6.18.44-fc-v1782 (amd64)
java: OpenJDK 64-Bit Server VM 21.0.13.1
dataset: data/scifact split=test queries=300
bm25: k1=1.2 b=0.75 | vectors: all-MiniLM-L6-v2:onnx:mean:l2:max256, exact cosine | hybrid: RRF k=60, depth 100 from each
```

| Mode | nDCG@10 | Recall@100 |
|---|---|---|
| keyword | 0.6827 | 0.9276 |
| vector | 0.6451 | 0.9250 |
| hybrid | 0.7179 | 0.9550 |

Sanity check: vector nDCG@10 0.6451 vs 64.508 published in the model's MTEB metadata (SciFact).
All three runs re-scored with pytrec_eval (pytrec_eval-terrier 0.5.11) from the saved .run files: identical to 4 decimals.
