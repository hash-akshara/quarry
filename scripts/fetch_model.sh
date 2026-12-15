#!/usr/bin/env bash
# Downloads all-MiniLM-L6-v2 (ONNX, fp32) and its tokenizer into models/all-minilm-l6-v2/.
# The files come from LangChain4j's Maven Central artifact, which repackages the
# Xenova/all-MiniLM-L6-v2 ONNX export of sentence-transformers/all-MiniLM-L6-v2
# (Apache 2.0). Maven Central is used because it is reachable from most CI and build
# environments; the SHA-256 below pins the exact model file.
set -euo pipefail
cd "$(dirname "$0")/.."
VERSION=1.25.0-beta35
EXPECTED_SHA256=759c3cd2b7fe7e93933ad23c4c9181b7396442a2ed746ec7c1d46192c469c46e
DEST=models/all-minilm-l6-v2
URL=https://repo1.maven.org/maven2/dev/langchain4j/langchain4j-embeddings-all-minilm-l6-v2/$VERSION/langchain4j-embeddings-all-minilm-l6-v2-$VERSION.jar

if [ -f "$DEST/model.onnx" ] && echo "$EXPECTED_SHA256  $DEST/model.onnx" | sha256sum -c --status; then
  echo "model already present"; exit 0
fi
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
curl -fsSL -o "$tmp/model.jar" "$URL"
mkdir -p "$DEST"
unzip -p "$tmp/model.jar" all-minilm-l6-v2.onnx > "$DEST/model.onnx"
unzip -p "$tmp/model.jar" all-minilm-l6-v2-tokenizer.json > "$DEST/tokenizer.json"
echo "$EXPECTED_SHA256  $DEST/model.onnx" | sha256sum -c
