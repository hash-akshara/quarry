package com.quarry.vector;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;

import java.io.IOException;
import java.nio.LongBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * all-MiniLM-L6-v2 sentence embeddings through ONNX Runtime on CPU.
 * <p>
 * Same recipe as sentence-transformers: WordPiece tokens -> BERT -> mean of the
 * token vectors (ignoring padding) -> L2 normalization. Texts longer than
 * maxTokens word pieces are truncated (256 is the model's training setting).
 * <p>
 * {@link OrtSession#run} is safe to call from several threads, so one instance
 * serves all requests.
 */
public final class OnnxEmbedder implements Embedder {

    public static final int DEFAULT_MAX_TOKENS = 256;

    private final OrtEnvironment env;
    private final OrtSession session;
    private final WordPieceTokenizer tokenizer;
    private final int maxTokens;
    private final int dimension;
    private final String signature;

    public OnnxEmbedder(Path modelDir, int maxTokens, int intraOpThreads) throws IOException {
        this.tokenizer = WordPieceTokenizer.fromTokenizerJson(modelDir.resolve("tokenizer.json"));
        this.maxTokens = maxTokens;
        try {
            env = OrtEnvironment.getEnvironment();
            OrtSession.SessionOptions opts = new OrtSession.SessionOptions();
            opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
            if (intraOpThreads > 0) {
                opts.setIntraOpNumThreads(intraOpThreads);
            }
            session = env.createSession(modelDir.resolve("model.onnx").toString(), opts);
        } catch (OrtException e) {
            throw new IOException("cannot load ONNX model from " + modelDir, e);
        }
        this.dimension = embedBatch(List.of("probe")).get(0).length;
        this.signature = "all-MiniLM-L6-v2:onnx:mean:l2:max" + maxTokens;
    }

    @Override
    public int dimension() {
        return dimension;
    }

    @Override
    public String signature() {
        return signature;
    }

    @Override
    public float[] embed(String text) {
        return embedBatch(List.of(text)).get(0);
    }

    @Override
    public List<float[]> embedBatch(List<String> texts) {
        int batch = texts.size();
        if (batch == 0) {
            return List.of();
        }
        int[][] ids = new int[batch][];
        int seqLen = 0;
        for (int i = 0; i < batch; i++) {
            ids[i] = tokenizer.encode(texts.get(i), maxTokens);
            seqLen = Math.max(seqLen, ids[i].length);
        }
        long[] inputIds = new long[batch * seqLen];
        long[] mask = new long[batch * seqLen];
        long[] types = new long[batch * seqLen];
        for (int i = 0; i < batch; i++) {
            for (int j = 0; j < ids[i].length; j++) {
                inputIds[i * seqLen + j] = ids[i][j];
                mask[i * seqLen + j] = 1;
            }
        }
        long[] shape = {batch, seqLen};
        try (OnnxTensor idsT = OnnxTensor.createTensor(env, LongBuffer.wrap(inputIds), shape);
             OnnxTensor maskT = OnnxTensor.createTensor(env, LongBuffer.wrap(mask), shape);
             OnnxTensor typesT = OnnxTensor.createTensor(env, LongBuffer.wrap(types), shape);
             OrtSession.Result out = session.run(Map.of("input_ids", idsT, "attention_mask", maskT, "token_type_ids", typesT))) {
            float[][][] hidden = (float[][][]) out.get(0).getValue();
            List<float[]> result = new ArrayList<>(batch);
            for (int i = 0; i < batch; i++) {
                result.add(meanPoolAndNormalize(hidden[i], ids[i].length));
            }
            return result;
        } catch (OrtException e) {
            throw new IllegalStateException("ONNX inference failed", e);
        }
    }

    /** Average of the first n token vectors (the real, unpadded tokens), scaled to unit length. */
    static float[] meanPoolAndNormalize(float[][] tokens, int n) {
        int dim = tokens[0].length;
        float[] v = new float[dim];
        for (int t = 0; t < n; t++) {
            for (int d = 0; d < dim; d++) {
                v[d] += tokens[t][d];
            }
        }
        for (int d = 0; d < dim; d++) {
            v[d] /= n;
        }
        return VectorMath.normalize(v);
    }

    @Override
    public void close() {
        try {
            session.close();
        } catch (OrtException e) {
            throw new IllegalStateException(e);
        }
    }
}
