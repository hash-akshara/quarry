# Stage 2: BM25 on BEIR SciFact

Data: official BEIR scifact.zip (MD5 5f7d1de60b170fc8027bb7898e2efca1). Hardware and timestamps are in each `*.txt` file. Tokenizer: Unicode split, lowercase, Lucene 33 stop words, Porter.
Title and abstract indexed as one field. Metrics re-checked with pytrec_eval (pytrec_eval-terrier 0.5.11) on the saved `.run` file: identical to 4 decimals.

| Run | Params chosen on | Test nDCG@10 | Test Recall@100 |
|---|---|---|---|
| BM25 default | none (k1=1.2, b=0.75) | 0.6827 | 0.9276 |
| BM25 tuned | train grid search (best k1=1.4, b=0.4; train nDCG@10 0.6980 vs 0.6942 default) | 0.6778 | 0.9242 |

Tuning on train did not carry over to test: the tuned setting scores 0.0049 lower on test. We report the default.

Reference: Anserini BM25 "flat" (title+text in one field) on SciFact reports nDCG@10 0.679, "multifield" 0.665
(Kamalloo et al., 2023, "Resources for Brewing BEIR", arXiv:2306.07471).
