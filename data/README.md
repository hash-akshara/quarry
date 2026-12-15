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

Option B gives 5,183 documents, 300 test queries (the SciFact dev claims) and 339 relevance pairs.
Its queries.jsonl holds only the 300 test queries; the BEIR zip also includes train claims.
