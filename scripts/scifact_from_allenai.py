#!/usr/bin/env python3
"""Convert the official AllenAI SciFact release into the BEIR layout.

Use this only if the BEIR zip cannot be downloaded. The BEIR SciFact test split
is the original SciFact *dev* split (300 claims), and its relevance labels are
each claim's cited_doc_ids. This script reproduces that:

  corpus.jsonl    {"_id", "title", "text"}  text = abstract sentences joined by spaces
  queries.jsonl   {"_id", "text"}           train + dev claims
  qrels/train.tsv query-id  corpus-id  score(=1)   from train claims (for tuning)
  qrels/test.tsv  query-id  corpus-id  score(=1)   from dev claims (for reporting)
Duplicate (query, doc) pairs are removed.

Usage:
  curl -O https://scifact.s3-us-west-2.amazonaws.com/release/latest/data.tar.gz
  mkdir allenai && tar xzf data.tar.gz -C allenai
  python3 scripts/scifact_from_allenai.py allenai/data data/scifact
"""
import json
import os
import sys


def main(src: str, dst: str) -> None:
    os.makedirs(os.path.join(dst, "qrels"), exist_ok=True)

    with open(os.path.join(src, "corpus.jsonl"), encoding="utf-8") as fin, \
            open(os.path.join(dst, "corpus.jsonl"), "w", encoding="utf-8") as fout:
        n_docs = 0
        for line in fin:
            if not line.strip():
                continue
            d = json.loads(line)
            fout.write(json.dumps({"_id": str(d["doc_id"]), "title": d["title"],
                                   "text": " ".join(d["abstract"])}, ensure_ascii=False) + "\n")
            n_docs += 1

    seen_queries = set()
    with open(os.path.join(dst, "queries.jsonl"), "w", encoding="utf-8") as fq:
        counts = {}
        for split, name in (("train", "claims_train.jsonl"), ("test", "claims_dev.jsonl")):
            pairs = []
            n_queries = 0
            with open(os.path.join(src, name), encoding="utf-8") as fin:
                for line in fin:
                    if not line.strip():
                        continue
                    c = json.loads(line)
                    qid = str(c["id"])
                    if qid in seen_queries:
                        sys.exit(f"query id {qid} appears in more than one split")
                    seen_queries.add(qid)
                    fq.write(json.dumps({"_id": qid, "text": c["claim"]}, ensure_ascii=False) + "\n")
                    n_queries += 1
                    for doc_id in c["cited_doc_ids"]:
                        pair = (qid, str(doc_id))
                        if pair not in pairs:
                            pairs.append(pair)
            with open(os.path.join(dst, "qrels", split + ".tsv"), "w", encoding="utf-8") as fout:
                fout.write("query-id\tcorpus-id\tscore\n")
                for q, d in pairs:
                    fout.write(f"{q}\t{d}\t1\n")
            counts[split] = (n_queries, len(pairs))

    print(f"docs={n_docs} " + " ".join(f"{k}: queries={q} qrels={p}" for k, (q, p) in counts.items()))


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(sys.argv[1], sys.argv[2])
