package com.intuit.marketing.trends.common.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient;
import software.amazon.awssdk.services.bedrockruntime.model.InvokeModelRequest;
import software.amazon.awssdk.services.bedrockruntime.model.InvokeModelResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
public class BedrockService {

    private final BedrockRuntimeClient bedrockClient;
    private final ObjectMapper objectMapper;
    private final String llmModelId;
    private final String embeddingModelId;

    /** Constructor for Spring — reads model IDs from config. */
    @org.springframework.beans.factory.annotation.Autowired
    public BedrockService(
            BedrockRuntimeClient bedrockClient,
            ObjectMapper objectMapper,
            @Value("${bedrock.model.llm:amazon.nova-pro-v1:0}") String llmModelId,
            @Value("${bedrock.model.embedding:amazon.titan-embed-text-v2:0}") String embeddingModelId) {
        this.bedrockClient = bedrockClient;
        this.objectMapper = objectMapper;
        this.llmModelId = llmModelId;
        this.embeddingModelId = embeddingModelId;
    }

    /** Constructor for non-Spring usage (Lambda, local runner). */
    public BedrockService(BedrockRuntimeClient bedrockClient, ObjectMapper objectMapper) {
        this.bedrockClient = bedrockClient;
        this.objectMapper = objectMapper;
        this.llmModelId = env("BEDROCK_MODEL_LLM", "amazon.nova-pro-v1:0");
        this.embeddingModelId = env("BEDROCK_MODEL_EMBEDDING", "amazon.titan-embed-text-v2:0");
    }

    private static String env(String key, String fallback) {
        String v = System.getenv(key);
        return v != null && !v.isEmpty() ? v : fallback;
    }

    /**
     * Invoke Nova Pro LLM with a prompt and return the text response.
     */
    public String invokeLlm(String systemPrompt, String userPrompt) {
        try {
            ObjectNode requestBody = objectMapper.createObjectNode();

            // Nova Pro uses the messages API format
            ArrayNode messages = objectMapper.createArrayNode();
            ObjectNode userMessage = objectMapper.createObjectNode();
            userMessage.put("role", "user");
            ArrayNode content = objectMapper.createArrayNode();
            ObjectNode textContent = objectMapper.createObjectNode();
            textContent.put("text", userPrompt);
            content.add(textContent);
            userMessage.set("content", content);
            messages.add(userMessage);

            requestBody.set("messages", messages);

            if (systemPrompt != null && !systemPrompt.isEmpty()) {
                ArrayNode systemArray = objectMapper.createArrayNode();
                ObjectNode systemText = objectMapper.createObjectNode();
                systemText.put("text", systemPrompt);
                systemArray.add(systemText);
                requestBody.set("system", systemArray);
            }

            ObjectNode inferenceConfig = objectMapper.createObjectNode();
            inferenceConfig.put("maxTokens", 4096);
            inferenceConfig.put("temperature", 0.3);
            inferenceConfig.put("topP", 0.9);
            requestBody.set("inferenceConfig", inferenceConfig);

            InvokeModelResponse response = bedrockClient.invokeModel(
                    InvokeModelRequest.builder()
                            .modelId(llmModelId)
                            .contentType("application/json")
                            .accept("application/json")
                            .body(SdkBytes.fromUtf8String(objectMapper.writeValueAsString(requestBody)))
                            .build()
            );

            JsonNode responseBody = objectMapper.readTree(
                    response.body().asString(StandardCharsets.UTF_8)
            );

            JsonNode contentArray = responseBody.path("output").path("message").path("content");
            if (contentArray.isMissingNode() || !contentArray.isArray() || contentArray.isEmpty()) {
                log.warn("LLM returned empty content: {}", responseBody);
                return "";
            }
            return contentArray.get(0).path("text").asText("");

        } catch (IOException e) {
            log.error("Failed to invoke LLM", e);
            throw new RuntimeException("LLM invocation failed", e);
        }
    }

    /**
     * Generate vector embeddings using Amazon Titan Text Embeddings.
     */
    public float[] generateEmbedding(String text) {
        try {
            ObjectNode requestBody = objectMapper.createObjectNode();
            requestBody.put("inputText", truncateText(text, 8000));
            requestBody.put("dimensions", 1024);
            requestBody.put("normalize", true);

            InvokeModelResponse response = bedrockClient.invokeModel(
                    InvokeModelRequest.builder()
                            .modelId(embeddingModelId)
                            .contentType("application/json")
                            .accept("application/json")
                            .body(SdkBytes.fromUtf8String(objectMapper.writeValueAsString(requestBody)))
                            .build()
            );

            JsonNode responseBody = objectMapper.readTree(
                    response.body().asString(StandardCharsets.UTF_8)
            );

            JsonNode embeddingNode = responseBody.path("embedding");
            float[] embedding = new float[embeddingNode.size()];
            for (int i = 0; i < embeddingNode.size(); i++) {
                embedding[i] = (float) embeddingNode.get(i).asDouble();
            }

            return embedding;

        } catch (IOException e) {
            log.error("Failed to generate embedding", e);
            throw new RuntimeException("Embedding generation failed", e);
        }
    }

    /**
     * Generate embeddings for multiple text chunks.
     */
    public List<float[]> generateEmbeddings(List<String> textChunks) {
        List<float[]> embeddings = new ArrayList<>();
        for (String chunk : textChunks) {
            embeddings.add(generateEmbedding(chunk));
        }
        return embeddings;
    }

    private String truncateText(String text, int maxChars) {
        if (text == null) return "";
        if (text.length() <= maxChars) return text;
        return text.substring(0, maxChars);
    }
}
