# Quarry

**Live demo:** https://quarry-production-757dec30.up.railway.app (Railway free plan; it sleeps when idle, so the first request after a pause is slower while it wakes up).

A search engine for scientific abstracts, written from scratch in Java 21. It finds documents by
keyword (BM25), by meaning (sentence embeddings), or both (reciprocal rank fusion), and returns
the top 10 in about a millisecond for keyword search.

No Lucene, Elasticsearch or vector database: the tokenizer, stemmer, inverted index, BM25, top-k
heap, LRU cache, exact vector search, HNSW graph, rank fusion and trie are all in this repository.
Libraries are used only for the web layer (Spring Boot), JSON (Jackson), tests (JUnit) and running
the embedding model (ONNX Runtime).

![Search page in hybrid mode](docs/screenshot.png)

## Results

All numbers below were measured, not estimated. Raw outputs, with the hardware and date of each run,
are in [`results/`](results). Data: BEIR SciFact (5,183 abstracts, 300 test queries) and BEIR FiQA
(57,638 posts, 648 test queries). Hardware for every run: a 4-core Intel Xeon @ 2.10 GHz cloud VM,
16 GB RAM, no GPU, OpenJDK 21.

### Retrieval quality on SciFact test (300 queries)

| Mode | nDCG@10 | Recall@100 |
|---|---|---|
| Keyword (BM25, k1=1.2, b=0.75) | 0.6827 | 0.9276 |
| Vector (all-MiniLM-L6-v2, exact cosine) | 0.6451 | 0.9250 |
| **Hybrid (RRF, k=60, top 100 of each)** | **0.7179** | **0.9550** |

- Hybrid beats both modes on both metrics.
- These scores were re-checked with `pytrec_eval`, the library BEIR uses, from the saved run files, and agree to 4 decimals.
- BM25 is within 0.004 of Anserini's single-field BM25 baseline (0.679, [Kamalloo et al. 2023](https://arxiv.org/abs/2306.07471)).
- The vector score matches the model's published MTEB SciFact score (64.51).
- BM25 tuning did not help. A grid search on the 809 *train* queries picked k1=1.4, b=0.4, which raised train nDCG@10 from 0.6942 to 0.6980. On test it scored 0.6778, lower than the defaults, so the defaults are kept ([`results/stage2-summary.md`](results/stage2-summary.md)).

### HNSW vs exact vector search on FiQA (57,638 vectors, 648 queries, 1 thread)

| Method | M | efSearch | Recall@10 vs exact | nDCG@10 | p50 (ms) | p99 (ms) |
|---|---|---|---|---|---|---|
| Exact | - | - | 1.0000 | 0.3687 | 32.55 | 36.48 |
| HNSW | 16 | 10 | 0.8735 | 0.3529 | 0.23 | 0.43 |
| HNSW | 16 | 40 | 0.9789 | 0.3622 | 0.56 | 0.92 |
| HNSW | 16 | 80 | 0.9934 | 0.3657 | 1.03 | 1.47 |
| HNSW | 16 | 160 | 0.9986 | 0.3689 | 2.02 | 2.91 |

- efConstruction is 200 throughout. Building the M=16 graph took 166 s on one thread, and the graph file is 6.6 MB.
- At efSearch=80, HNSW is about 32× faster at p50 and returns 99.3% of the exact top 10.
- The full grid (M = 8, 16, 32 and efSearch = 10 to 320) is in [`results/stage5-hnsw-fiqa.md`](results/stage5-hnsw-fiqa.md).
- On SciFact (5,183 vectors), exact search is already fast, so the app uses exact search by default (`quarry.vector.search=exact`).

### Latency and throughput (`GET /search`, keyword mode, k6, closed loop)

| Cache | Users | QPS | p50 (ms) | p99 (ms) |
|---|---|---|---|---|
| off | 1 | 649 | 1.32 | 3.03 |
| off | 10 | 2,426 | 3.36 | 12.35 |
| off | 50 | 2,854 | 14.03 | 60.52 |
| on | 1 | 1,901 | 0.35 | 0.95 |
| on | 10 | 8,478 | 0.83 | 4.25 |
| on | 50 | 10,898 | 3.54 | 17.02 |

- k6 and the server shared the same 4 cores.
- The queries are the 300 SciFact test queries chosen at random, so with the cache on every request hits it after warm-up. Treat "cache on" as the best case for repeated queries.
- In hybrid mode with the cache off, every request also embeds the query on CPU. That gives 103 QPS at 1 user (p50 8.38 ms) and 300 QPS at 50 users (p50 157 ms, p99 361 ms). With the cache on, hybrid reaches 9,043 QPS at 50 users. See [`results/stage4-loadtest-hybrid.md`](results/stage4-loadtest-hybrid.md).

### Container

- The image is 810 MB on disk. The Dockerfile pins the JVM for a 512 MB container: 160 MB heap, capped metaspace, code cache and stacks, 2 malloc arenas, 32 request threads and a 500-entry cache. ONNX Runtime holds about 175 MB of native memory for the model.
- With those limits, 10,800 requests from 30 concurrent clients (all three modes, k = 10 and 100) at 512 MB and 1 CPU all returned 200. Peak RSS was 449 MB, with no OOM kill.
- With a 512 MB limit and 1 CPU, it starts in 13 s and used 414 MiB after 600 keyword and hybrid queries, without being killed.
- At 0.1 CPU, the CPU share of some free hosts, startup took 129 s. Uncached hybrid queries then had a median of 949 ms.
- Details are in [`results/stage6-container.md`](results/stage6-container.md).

## Architecture

```mermaid
flowchart LR
    subgraph Build["Offline, once (Docker build)"]
        C[corpus.jsonl] --> T[Tokenizer<br/>split · lowercase · stop words · Porter]
        T --> IB[IndexBuilder] --> IDX[(scifact.idx<br/>inverted index)]
        C --> WP[WordPiece tokenizer] --> ONNX1[MiniLM via ONNX Runtime<br/>mean pool · L2 norm] --> VEC[(scifact.vec<br/>384-d vectors)]
    end

    subgraph Serve["Spring Boot app"]
        API[/GET /search, /autocomplete, /stats, /health/] --> V[Validation → 400]
        V --> CACHE{LRU cache<br/>query · k · mode}
        CACHE -- miss --> R[Retriever]
        R -- keyword --> BM[BM25 term-at-a-time<br/>+ bounded min-heap]
        R -- vector --> E[Embed query] --> VS[Exact cosine or HNSW]
        R -- hybrid --> RRF[Reciprocal rank fusion k=60]
        BM --> RRF
        VS --> RRF
        R --> H[Highlighter<br/>stem matches → char spans]
        API --> TRIE[Trie autocomplete<br/>top-k cached per node]
    end

    IDX --> BM
    VEC --> VS
    H --> PAGE[Search page<br/>textContent only, no innerHTML]
```

| Package | What it does |
|---|---|
| `data` | BEIR loader (corpus, queries, qrels). Bad lines fail loudly with file and line number. |
| `text` | Tokenizer and Porter stemmer (0 differences from NLTK's reference version on 30,622 SciFact words). |
| `index` | Inverted index stored as `int[]` postings, with binary save/load (delta + varint encoding, CRC32, atomic write). |
| `rank` | BM25, the bounded min-heap `TopK`, and reciprocal rank fusion. |
| `eval` | nDCG@10, Recall@100, and the evaluator over a qrels split. |
| `vector` | WordPiece tokenizer, ONNX embedder, vector store, exact search and HNSW. |
| `search` | The retriever for the three modes, plus the highlighter. |
| `cache` | Thread-safe LRU cache (hash map + doubly linked list). |
| `suggest` | Trie autocomplete. |
| `api` | Spring Boot controllers, validation and error JSON. |
| `cli` | Index build, search REPL, evaluation, BM25 tuning, mode comparison, embedding and the HNSW benchmark. |

## Design decisions

- **Porter stemming and Lucene's 33 stop words.** This matches the BM25 baselines we compare against, so the score is a real correctness check. The stemmer sits behind an interface.
- **Dense doc ids with primitive arrays.** Postings are parallel `int[]` arrays sorted by doc id, at about 8 bytes per posting instead of about 40 for boxed objects. The saved index is 1.39 MB for an 8.0 MB corpus.
- **Term-at-a-time BM25 into a score array.** Only documents that contain a query term are touched. The length normalization is precomputed per document.
- **Bounded min-heap for top-k.** Selection is O(n log k) instead of O(n log n). Ties go to the lower doc id, so results are identical on every run.
- **RRF instead of score blending.** BM25 scores are unbounded and cosine scores lie in [-1, 1]. Fusing by rank needs no normalization and no tuning (k=60 comes from the original paper).
- **Tokenizer and pooling written in Java.** No native tokenizer library is needed. The tokenizer was checked against Hugging Face `tokenizers` on 6,292 texts (0 differences), and the embeddings match Python ONNX Runtime (minimum cosine 0.99999964).
- **One lock in the LRU cache.** Every `get` reorders the list, so a read-write lock would gain nothing. Values are computed outside the lock, so a slow search never blocks other requests.
- **Precomputed top-k in each trie node.** A lookup costs O(prefix length), however many words share the prefix.
- **Everything checked on load.** Index, vector and graph files carry a checksum plus the tokenizer or model signature. A stale or corrupt file is rebuilt instead of silently giving wrong results.

## Limitations

- **Single-node, in-memory, read-only.** There are no incremental updates; changing the corpus means rebuilding the files.
- **HNSW is built on one thread.** It takes 166 s for 57,638 vectors at M=16. A production build would insert in parallel.
- **Vector search is plain Java.** The exact search loops are not SIMD-vectorized (no `jdk.incubator.vector`), so exact search on FiQA takes about 32 ms.
- **Query embedding costs CPU time on every uncached vector or hybrid query.** See the hybrid load test.
- **Autocomplete completes single words by document frequency.** It has no phrase or query-log model, so "vitamin d defi" suggests "defined" before "deficiency".
- **The stop list includes "not" and "no".** Negation matters in scientific claims, and BM25 ignores it.
- **The load test is optimistic for the cache** (see above), and it ran on the same machine as the server.
- **English only.** The stemmer, the stop words and the embedding model are all English.

## How to run

Requirements: Java 21 and Maven 3.9. Docker is optional. The SciFact data, the model and the indexes take about 110 MB; FiQA adds about 130 MB.

```bash
# 1. Data and model
curl -LO https://public.ukp.informatik.tu-darmstadt.de/thakur/BEIR/datasets/scifact.zip
unzip scifact.zip -d data/
scripts/fetch_model.sh                       # all-MiniLM-L6-v2 ONNX (90 MB) from Maven Central

# 2. Tests
mvn verify

# 3. Run the app (the first start builds the index and embeds the corpus, about 2 minutes on 4 cores)
mvn -DskipTests package
java -jar target/quarry-0.1.0-SNAPSHOT.jar   # http://localhost:8080
```

Or with Docker:

```bash
docker build -t quarry .
docker run -p 8080:8080 quarry
```

### API

| Endpoint | Description |
|---|---|
| `GET /search?q=...&k=10&mode=keyword\|vector\|hybrid` | Results with scores, highlight spans, `tookMs` and `cached`. `k` is 1 to 100, `q` at most 500 characters. |
| `GET /autocomplete?prefix=...&limit=8` | Completes the last word; `limit` is 1 to 20. |
| `GET /stats` | Documents, vocabulary, index and vector file sizes, cache hits, misses and hit rate. |
| `GET /health` | `{"status":"UP"}` |

Bad input returns `400` with `{"status":400,"error":"Bad Request","message":"parameter 'k' must be between 1 and 100","path":"/search"}`.

### Reproducing the results

```bash
CLI="mvn -q compile exec:java -Dexec.mainClass"
$CLI=com.quarry.cli.Evaluate     -Dexec.args="data/scifact index/scifact.idx test 1.2 0.75 results/stage2-bm25-test-default"
$CLI=com.quarry.cli.TuneBm25     -Dexec.args="data/scifact index/scifact.idx results/stage2-bm25-tuning-train.tsv"
$CLI=com.quarry.cli.EmbedCorpus  -Dexec.args="data/scifact models/all-minilm-l6-v2 index/scifact.vec"
$CLI=com.quarry.cli.CompareModes -Dexec.args="data/scifact index/scifact.idx index/scifact.vec models/all-minilm-l6-v2 test results/stage5-modes-scifact"
$CLI=com.quarry.cli.EmbedCorpus  -Dexec.args="data/fiqa models/all-minilm-l6-v2 index/fiqa.vec"
$CLI=com.quarry.cli.HnswBenchmark -Dexec.args="data/fiqa index/fiqa.vec models/all-minilm-l6-v2 test results/stage5-hnsw-fiqa"
loadtest/run.sh                              # needs k6
$CLI=com.quarry.cli.Search       -Dexec.args="data/scifact index/scifact.idx"   # interactive search
```

### Configuration

Set these in `application.properties` or as environment variables, for example `QUARRY_VECTOR_SEARCH=hnsw`:

| Property | Default | Purpose |
|---|---|---|
| `quarry.bm25.k1`, `quarry.bm25.b` | 1.2, 0.75 | BM25 parameters |
| `quarry.cache.enabled`, `quarry.cache.capacity` | true, 10000 | LRU result cache |
| `quarry.vector.enabled` | true | Set to false to run keyword-only, without loading the model |
| `quarry.vector.search` | exact | `exact` or `hnsw` |
| `quarry.vector.hnsw.m`, `.ef-construction`, `.ef-search` | 16, 200, 100 | HNSW parameters |
| `quarry.vector.rrf-k`, `quarry.vector.fusion-depth` | 60, 100 | Hybrid fusion |

## Deploying to Railway (free plan)

1. In Railway, create a New Project, choose Deploy from GitHub repo, and pick this repo. Railway finds the `Dockerfile` and builds it. The build downloads SciFact and the model, then embeds the corpus, which takes several minutes.
2. The app reads Railway's `PORT` variable (`server.port=${PORT:8080}`), so no port setting is needed.
3. Under Settings → Networking → Generate Domain, create the public URL.
4. Under Settings → Serverless, turn on sleeping when idle, so the service stops between visits and stays within the free usage.

## Deploying to Google Cloud Run

Cloud Run needs a Google Cloud project with billing enabled. Its free tier covers light use, but it requires a billing account.

```bash
PROJECT=your-project-id
REGION=us-central1
gcloud config set project $PROJECT
gcloud services enable run.googleapis.com artifactregistry.googleapis.com cloudbuild.googleapis.com
gcloud artifacts repositories create quarry --repository-format=docker --location=$REGION

# Build in the cloud (no local Docker needed) and push
gcloud builds submit --tag $REGION-docker.pkg.dev/$PROJECT/quarry/quarry:latest --machine-type=e2-highcpu-8

# Deploy: measured use is about 415 MiB, so 1 GiB leaves headroom; min-instances 0 scales to zero when idle
gcloud run deploy quarry \
  --image $REGION-docker.pkg.dev/$PROJECT/quarry/quarry:latest \
  --region $REGION --allow-unauthenticated \
  --memory 1Gi --cpu 1 --concurrency 80 --min-instances 0 --max-instances 2
```

Cloud Run sets `PORT`, and the app listens on it. The image already contains the index, vectors and
model, so a cold start only loads files and never re-embeds.

## License

No license file yet; choose one before publishing. SciFact and FiQA are distributed through BEIR under their own licenses. all-MiniLM-L6-v2 is Apache 2.0.
