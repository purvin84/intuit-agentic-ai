package com.intuit.marketing.trends.common.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * Vector embedding generated from crawled content using Amazon Titan Text.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VectorEmbedding {

    private String id;
    private String sourceUrl;
    private float[] embedding;
    private String textChunk;
    private int chunkIndex;
    private Instant generatedAt;
    private String modelId;
}
