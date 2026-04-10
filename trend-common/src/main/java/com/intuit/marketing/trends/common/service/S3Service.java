package com.intuit.marketing.trends.common.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
public class S3Service {

    private final S3Client s3Client;
    private final ObjectMapper objectMapper;
    private final String dataBucket;
    private final String vectorBucket;

    /** Constructor for Spring — reads bucket names from config. */
    @org.springframework.beans.factory.annotation.Autowired
    public S3Service(
            S3Client s3Client,
            ObjectMapper objectMapper,
            @Value("${s3.bucket.data:trend-intelligence-data}") String dataBucket,
            @Value("${s3.bucket.vectors:trend-intelligence-vectors}") String vectorBucket) {
        this.s3Client = s3Client;
        this.objectMapper = objectMapper;
        this.dataBucket = dataBucket;
        this.vectorBucket = vectorBucket;
    }

    /** Constructor for non-Spring usage (Lambda, local runner). */
    public S3Service(S3Client s3Client, ObjectMapper objectMapper) {
        this.s3Client = s3Client;
        this.objectMapper = objectMapper;
        this.dataBucket = env("S3_BUCKET_DATA", "trend-intelligence-data");
        this.vectorBucket = env("S3_BUCKET_VECTORS", "trend-intelligence-vectors");
    }

    private static String env(String key, String fallback) {
        String v = System.getenv(key);
        return v != null && !v.isEmpty() ? v : fallback;
    }

    /**
     * Generate a timestamp path in yyyy/MM/dd/HH/mm format with minutes
     * rounded DOWN to the nearest 5-minute interval.
     * Example: 2026/04/09/16/05, 2026/04/09/16/10, 2026/04/09/16/15
     */
    static String timestampPath() {
        ZonedDateTime now = Instant.now().atZone(ZoneOffset.UTC);
        int roundedMinute = (now.getMinute() / 5) * 5;
        return String.format("%04d/%02d/%02d/%02d/%02d",
                now.getYear(), now.getMonthValue(), now.getDayOfMonth(),
                now.getHour(), roundedMinute);
    }

    public String storeMarkdown(String sourceUrl, String markdownContent) {
        String key = String.format("raw-markdown/%s/%s.md",
                timestampPath(), UUID.randomUUID());

        s3Client.putObject(
                PutObjectRequest.builder()
                        .bucket(dataBucket)
                        .key(key)
                        .contentType("text/markdown")
                        .metadata(java.util.Map.of("source-url", sourceUrl))
                        .build(),
                RequestBody.fromString(markdownContent, StandardCharsets.UTF_8)
        );

        log.info("Stored markdown for {} at s3://{}/{}", sourceUrl, dataBucket, key);
        return String.format("s3://%s/%s", dataBucket, key);
    }

    public String storeUrlList(List<String> urls) {
        String key = String.format("url-lists/%s/%s.json",
                timestampPath(), UUID.randomUUID());

        try {
            String json = objectMapper.writeValueAsString(urls);
            s3Client.putObject(
                    PutObjectRequest.builder()
                            .bucket(dataBucket)
                            .key(key)
                            .contentType("application/json")
                            .build(),
                    RequestBody.fromString(json, StandardCharsets.UTF_8)
            );
            log.info("Stored URL list with {} URLs at s3://{}/{}", urls.size(), dataBucket, key);
            return String.format("s3://%s/%s", dataBucket, key);
        } catch (IOException e) {
            throw new RuntimeException("Failed to serialize URL list", e);
        }
    }

    public List<String> readUrlList(String s3Path) {
        String[] parts = parseS3Path(s3Path);
        try {
            var response = s3Client.getObjectAsBytes(
                    GetObjectRequest.builder()
                            .bucket(parts[0])
                            .key(parts[1])
                            .build()
            );
            return objectMapper.readValue(
                    response.asByteArray(),
                    new TypeReference<List<String>>() {}
            );
        } catch (IOException e) {
            throw new RuntimeException("Failed to read URL list from " + s3Path, e);
        }
    }

    /**
     * Store a VectorEmbedding (embedding + text chunk) as a JSON file in S3.
     * All chunks for a single crawl job share a prefix so they can be listed together.
     *
     * @param prefix  Shared prefix for this batch (e.g. "vectors/2026-04-09/<uuid>")
     * @param embedding The VectorEmbedding containing both the vector and the text chunk
     * @return The full S3 path of the stored file
     */
    public String storeEmbeddingJson(String prefix, com.intuit.marketing.trends.common.model.VectorEmbedding embedding) {
        String key = String.format("%s/chunk-%03d.json", prefix, embedding.getChunkIndex());

        try {
            // Temporarily null-out the float[] for JSON serialization (stored separately as base64)
            // Actually, store embedding as a list of floats for readability/portability
            String json = objectMapper.writeValueAsString(embedding);
            s3Client.putObject(
                    PutObjectRequest.builder()
                            .bucket(vectorBucket)
                            .key(key)
                            .contentType("application/json")
                            .metadata(java.util.Map.of("source-url", embedding.getSourceUrl()))
                            .build(),
                    RequestBody.fromString(json, StandardCharsets.UTF_8)
            );
            return String.format("s3://%s/%s", vectorBucket, key);
        } catch (IOException e) {
            throw new RuntimeException("Failed to store embedding JSON", e);
        }
    }

    /**
     * Generate a unique S3 prefix for a batch of embeddings from one source URL.
     */
    public String generateEmbeddingPrefix(String sourceUrl) {
        return String.format("vectors/%s/%s",
                timestampPath(), UUID.randomUUID());
    }

    /**
     * List and read all VectorEmbedding JSON files under a given S3 prefix.
     * Used by TrendAnalysisTool to retrieve the text chunks + embeddings.
     */
    public java.util.List<com.intuit.marketing.trends.common.model.VectorEmbedding> readEmbeddings(String s3Prefix) {
        String[] parts = parseS3Path(s3Prefix);
        String bucket = parts[0];
        String prefix = parts[1];

        // List all objects under the prefix
        ListObjectsV2Response listResponse = s3Client.listObjectsV2(
                ListObjectsV2Request.builder()
                        .bucket(bucket)
                        .prefix(prefix)
                        .build()
        );

        java.util.List<com.intuit.marketing.trends.common.model.VectorEmbedding> embeddings = new java.util.ArrayList<>();
        for (S3Object obj : listResponse.contents()) {
            try {
                var response = s3Client.getObjectAsBytes(
                        GetObjectRequest.builder()
                                .bucket(bucket)
                                .key(obj.key())
                                .build()
                );
                com.intuit.marketing.trends.common.model.VectorEmbedding emb = objectMapper.readValue(
                        response.asByteArray(),
                        com.intuit.marketing.trends.common.model.VectorEmbedding.class
                );
                embeddings.add(emb);
            } catch (IOException e) {
                log.warn("Failed to read embedding {}: {}", obj.key(), e.getMessage());
            }
        }

        embeddings.sort(java.util.Comparator.comparingInt(
                com.intuit.marketing.trends.common.model.VectorEmbedding::getChunkIndex));
        log.info("Read {} embeddings from {}", embeddings.size(), s3Prefix);
        return embeddings;
    }

    public String readContent(String s3Path) {
        String[] parts = parseS3Path(s3Path);
        var response = s3Client.getObjectAsBytes(
                GetObjectRequest.builder()
                        .bucket(parts[0])
                        .key(parts[1])
                        .build()
        );
        return response.asUtf8String();
    }

    private String[] parseS3Path(String s3Path) {
        String path = s3Path.replace("s3://", "");
        int slashIndex = path.indexOf('/');
        return new String[]{
                path.substring(0, slashIndex),
                path.substring(slashIndex + 1)
        };
    }
}
