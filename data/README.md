# Data

Datasets are not committed. Quarry reads the BEIR layout:

```
data/scifact/corpus.jsonl
data/scifact/queries.jsonl
data/scifact/qrels/test.tsv
```

**Option A, BEIR zip (preferred):**

```
curl -LO https://public.ukp.informatik.tu-darmstadt.de/thakur/BEIR/datasets/scifact.zip
unzip scifact.zip -d data/
```

**Option B, official AllenAI release, converted to BEIR layout** (used when the BEIR host is unreachable):

```
curl -LO https://scifact.s3-us-west-2.amazonaws.com/release/latest/data.tar.gz
mkdir -p /tmp/allenai && tar xzf data.tar.gz -C /tmp/allenai
python3 scripts/scifact_from_allenai.py /tmp/allenai/data data/scifact
```

Option B gives 5,183 documents, 1,109 queries, `qrels/train.tsv` (809 train claims, 919 pairs, used only
for tuning) and `qrels/test.tsv` (300 test claims, the SciFact dev split, 339 pairs, used for reporting).
