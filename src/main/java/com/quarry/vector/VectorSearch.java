package com.quarry.vector;

import com.quarry.rank.ScoredDoc;

import java.util.List;

/** k nearest stored vectors to a unit-length query, best first, score = cosine similarity. */
public interface VectorSearch {

    List<ScoredDoc> search(float[] query, int k);
}
