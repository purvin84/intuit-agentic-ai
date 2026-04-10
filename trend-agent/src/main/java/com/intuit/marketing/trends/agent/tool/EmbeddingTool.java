package com.intuit.marketing.trends.agent.tool;

import com.intuit.marketing.trends.common.model.VectorEmbedding;
import com.intuit.marketing.trends.common.service.BedrockService;
import com.intuit.marketing.trends.common.service.S3Service;
import com.intuit.marketing.trends.common.util.TextChunker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.core.document.Document;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Generates vector embeddings from crawled content stored in S3.
 *
 * Reads markdown from S3 (via s3_path from crawl_website), chunks it,
 * generates Titan Text embeddings, and stores each chunk+embedding as
 * a JSON document in S3 under a shared prefix.
 *
 * Returns the embeddings_s3_prefix which TrendAnalysisTool uses to
 * retrieve the text chunks and their embeddings for trend identification.
 */
@Slf4j
@RequiredArgsConstructor
public class EmbeddingTool implements AgentTool {

    private final BedrockService bedrockService;
    private final S3Service s3Service;

    @Override
    public String name() { return "generate_embeddings"; }

    @Override
    public String description() {
        return "Generates vector embeddings from crawled content stored in S3. " +
                "Pass the s3_path returned by crawl_website. The tool reads the content, " +
                "chunks it, generates Titan Text embeddings, and stores each chunk with its " +
                "embedding as JSON in S3. Returns an embeddings_s3_prefix that identify_trends " +
                "uses to retrieve the embeddings for trend analysis.";
    }

    @Override
    public Document inputSchema() {
        return Document.mapBuilder()
                .putString("type", "object")
                .putDocument("properties", Document.mapBuilder()
                        .putDocument("s3_path", Document.mapBuilder()
                                .putString("type", "string")
                                .putString("description", "S3 path from crawl_website result")
                                .build())
                        .putDocument("source_url", Document.mapBuilder()
                                .putString("type", "string")
                                .putString("description", "The original URL that was crawled")
                                .build())
                        .build())
                .putDocument("required", Document.listBuilder()
                        .addString("s3_path")
                        .addString("source_url")
                        .build())
                .build();
    }

    @Override
    public String execute(Document input) {
        var params = input.asMap();
        String s3Path = params.get("s3_path").asString();
        String sourceUrl = params.get("source_url").asString();

        log.info("generate_embeddings: reading from {} for {}", s3Path, sourceUrl);

        String content;
        try {
            content = s3Service.readContent(s3Path);
        } catch (Exception e) {
            log.error("Failed to read content from S3: {}", s3Path, e);
            return String.format("{\"success\":false,\"error\":\"Cannot read %s\"}", s3Path);
        }

        List<String> chunks = TextChunker.chunk(content);
        String prefix = s3Service.generateEmbeddingPrefix(sourceUrl);
        String s3Prefix = String.format("s3://%s/%s",
                System.getenv("S3_BUCKET_VECTORS") != null
                        ? System.getenv("S3_BUCKET_VECTORS")
                        : "trend-intelligence-vectors",
                prefix);

        int successCount = 0;

        for (int i = 0; i < chunks.size(); i++) {
            try {
                String chunk = chunks.get(i);
                float[] embeddingVector = bedrockService.generateEmbedding(chunk);

                VectorEmbedding embedding = VectorEmbedding.builder()
                        .id(UUID.randomUUID().toString())
                        .sourceUrl(sourceUrl)
                        .embedding(embeddingVector)
                        .textChunk(chunk)
                        .chunkIndex(i)
                        .generatedAt(Instant.now())
                        .modelId("amazon.titan-embed-text-v2:0")
                        .build();

                s3Service.storeEmbeddingJson(prefix, embedding);
                successCount++;

            } catch (Exception e) {
                log.error("Failed to embed chunk {} of {}: {}", i, sourceUrl, e.getMessage());
            }
        }

        log.info("generate_embeddings: {} of {} chunks stored under {}", successCount, chunks.size(), s3Prefix);
        return String.format(
                "{\"success\":true,\"source_url\":\"%s\",\"total_chunks\":%d," +
                "\"embeddings_generated\":%d,\"embeddings_s3_prefix\":\"%s\"}",
                sourceUrl, chunks.size(), successCount, s3Prefix);
    }
}
