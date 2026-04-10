package com.intuit.marketing.trends.agent;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.SQSEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.intuit.marketing.trends.agent.agent.TrendIntelligenceAgent;
import com.intuit.marketing.trends.agent.tool.*;
import com.intuit.marketing.trends.common.model.CrawlJob;
import com.intuit.marketing.trends.common.repository.SourceRepository;
import com.intuit.marketing.trends.common.repository.TrendRepository;
import com.intuit.marketing.trends.common.service.BedrockService;
import com.intuit.marketing.trends.common.service.S3Service;
import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.http.apache.ApacheHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.s3.S3Client;

import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;

/**
 * AWS Lambda handler triggered by SQS messages.
 *
 * This handler is intentionally thin — it only:
 *   1. Parses the CrawlJob from the SQS message
 *   2. Builds the AI Agent with all registered tools
 *   3. Invokes the agent with a prompt containing the URL list
 *
 * The agent (powered by Nova Pro via Bedrock Converse API) autonomously
 * decides which tools to call and in what order to crawl, store, embed,
 * and identify marketing trends.
 */
@Slf4j
public class TrendAgentHandler implements RequestHandler<SQSEvent, String> {

    private final ObjectMapper objectMapper;
    private final TrendIntelligenceAgent agent;
    private final S3Service s3Service;

    public TrendAgentHandler() {
        this.objectMapper = new ObjectMapper();
        this.objectMapper.registerModule(new JavaTimeModule());

        String region = System.getenv("AWS_REGION") != null
                ? System.getenv("AWS_REGION") : "us-east-1";
        String modelId = System.getenv("BEDROCK_MODEL_ID") != null
                ? System.getenv("BEDROCK_MODEL_ID") : "amazon.nova-pro-v1:0";

        // --- AWS clients ---
        DynamoDbClient ddbClient = DynamoDbClient.builder().region(Region.of(region)).build();
        DynamoDbEnhancedClient enhancedClient = DynamoDbEnhancedClient.builder()
                .dynamoDbClient(ddbClient).build();
        S3Client s3Client = S3Client.builder().region(Region.of(region)).build();
        BedrockRuntimeClient bedrockClient = BedrockRuntimeClient.builder()
                .region(Region.of(region))
                .httpClient(ApacheHttpClient.builder()
                        .socketTimeout(Duration.ofMinutes(5))
                        .connectionTimeout(Duration.ofSeconds(10))
                        .build())
                .overrideConfiguration(ClientOverrideConfiguration.builder()
                        .apiCallTimeout(Duration.ofMinutes(10))
                        .apiCallAttemptTimeout(Duration.ofMinutes(5))
                        .build())
                .build();

        // --- Shared services ---
        this.s3Service = new S3Service(s3Client, objectMapper);
        BedrockService bedrockService = new BedrockService(bedrockClient, objectMapper);
        SourceRepository sourceRepository = new SourceRepository(enhancedClient, "TrendSources");
        TrendRepository trendRepository = new TrendRepository(enhancedClient, "TrendTopics");
        com.intuit.marketing.trends.common.repository.CrawlDedupRepository dedupRepository =
                new com.intuit.marketing.trends.common.repository.CrawlDedupRepository(enhancedClient, "CrawlContentDedup");

        // --- Register tools ---
        ToolRegistry toolRegistry = new ToolRegistry();
        software.amazon.awssdk.services.secretsmanager.SecretsManagerClient secretsClient =
                software.amazon.awssdk.services.secretsmanager.SecretsManagerClient.builder()
                        .region(Region.of(region)).build();
        com.intuit.marketing.trends.common.service.SecretsService secretsService =
                new com.intuit.marketing.trends.common.service.SecretsService(secretsClient);
        toolRegistry.register(new WebCrawlTool(s3Service, dedupRepository, sourceRepository, secretsService));
        toolRegistry.register(new EmbeddingTool(bedrockService, s3Service));
        toolRegistry.register(new TrendAnalysisTool(bedrockService, trendRepository, s3Service));
        toolRegistry.register(new SourceUpdaterTool(sourceRepository));

        // --- Create agent ---
        this.agent = new TrendIntelligenceAgent(bedrockClient, toolRegistry, modelId);
    }

    @Override
    public String handleRequest(SQSEvent event, Context context) {
        log.info("Lambda triggered with {} SQS message(s)", event.getRecords().size());

        int processed = 0;
        int errors = 0;

        for (SQSEvent.SQSMessage message : event.getRecords()) {
            try {
                CrawlJob job = objectMapper.readValue(message.getBody(), CrawlJob.class);
                log.info("Crawl job: {} ({} URLs)", job.getJobId(), job.getUrls().size());

                // Resolve URLs from S3 if the inline list is empty
                List<String> urls = job.getUrls();
                if (urls == null || urls.isEmpty()) {
                    urls = s3Service.readUrlList(job.getS3UrlListPath());
                }

                // Build the user prompt with the URL list
                String userPrompt = buildPrompt(urls);

                // Invoke the agent — it handles everything from here
                String result = agent.run(userPrompt);
                log.info("Agent result for job {}: {}", job.getJobId(), result);

                processed++;
            } catch (Exception e) {
                log.error("Failed to process message: {}", message.getMessageId(), e);
                errors++;
            }
        }

        String summary = String.format("Processed: %d, Errors: %d", processed, errors);
        log.info("Lambda complete: {}", summary);
        return summary;
    }

    private String buildPrompt(List<String> urls) {
        String urlList = urls.stream()
                .map(url -> "  - " + url)
                .collect(Collectors.joining("\n"));

        return String.format("""
                Process the following %d URLs for marketing trend intelligence.
                For each URL, crawl it, store the markdown, generate embeddings,
                and update the source record. After all URLs are processed,
                retrieve existing trends, identify new/updated trends from the
                crawled content, and persist them.

                URLs to process:
                %s
                """, urls.size(), urlList);
    }
}
