package com.intuit.marketing.trends.agent.agent;

import com.intuit.marketing.trends.agent.tool.ToolRegistry;
import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.core.document.Document;
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient;
import software.amazon.awssdk.services.bedrockruntime.model.*;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.stream.Collectors;

/**
 * AI Agent powered by Amazon Nova Pro via the Bedrock Converse API.
 *
 * Implements the full agentic loop with PARALLEL tool execution:
 *   1. Send messages + tool definitions to the LLM
 *   2. If the LLM returns multiple tool_use blocks, execute them IN PARALLEL
 *   3. Send all tool results back
 *   4. Repeat until end_turn
 *
 * The system prompt instructs the LLM to batch independent tool calls
 * (e.g. crawl all URLs in one turn) so they execute concurrently.
 */
@Slf4j
public class TrendIntelligenceAgent {

    private static final int MAX_ITERATIONS = 50;
    private static final String SYSTEM_PROMPT = """
            You are a Marketing Trend Intelligence Agent. Process a list of URLs to identify
            marketing trends.

            PHASE 1 — CRAWL (parallel):
            Call crawl_website for ALL URLs in a SINGLE response. Issue one tool call per URL
            in the same turn — they will execute in parallel. Do NOT crawl one at a time.

            PHASE 2 — PROCESS RESULTS:
            For each crawl_website result:
            - If "duplicate":true → skip, content unchanged since last crawl.
            - If "success":false → skip, crawl failed.
            - If "duplicate":false → call generate_embeddings with its s3_path and source_url,
              and call update_source_crawled with the source_url.
            You may batch multiple generate_embeddings calls in one turn too.

            PHASE 3 — IDENTIFY TRENDS:
            After all URLs are processed, call identify_trends ONCE with ALL
            embeddings_s3_prefix values (comma-separated) and source_urls (comma-separated).
            Only include prefixes from non-duplicate URLs.

            IMPORTANT:
            - Issue MULTIPLE tool calls in a single response when they are independent.
            - Pass s3_path and embeddings_s3_prefix values between tools.
            - Do NOT pass large content as parameters.
            - When done, provide a brief summary including counts of new vs duplicate URLs.
            """;

    private final BedrockRuntimeClient bedrockClient;
    private final ToolRegistry toolRegistry;
    private final String modelId;
    private final ExecutorService toolExecutor;

    public TrendIntelligenceAgent(BedrockRuntimeClient bedrockClient,
                                  ToolRegistry toolRegistry,
                                  String modelId) {
        this.bedrockClient = bedrockClient;
        this.toolRegistry = toolRegistry;
        this.modelId = modelId;
        this.toolExecutor = Executors.newFixedThreadPool(10, r -> {
            Thread t = new Thread(r, "tool-exec");
            t.setDaemon(true);
            return t;
        });
    }

    public String run(String userPrompt) {
        log.info("Agent starting. Model: {}. Tools: {}", modelId, toolRegistry.getToolNames());

        List<Message> messages = new ArrayList<>();
        messages.add(Message.builder()
                .role(ConversationRole.USER)
                .content(ContentBlock.fromText(userPrompt))
                .build());

        ToolConfiguration toolConfig = toolRegistry.toToolConfiguration();

        List<SystemContentBlock> systemPrompt = List.of(
                SystemContentBlock.builder().text(SYSTEM_PROMPT).build()
        );

        for (int iteration = 1; iteration <= MAX_ITERATIONS; iteration++) {
            log.info("=== Agent iteration {}/{} ===", iteration, MAX_ITERATIONS);

            ConverseResponse response;
            try {
                response = bedrockClient.converse(ConverseRequest.builder()
                        .modelId(modelId)
                        .messages(messages)
                        .system(systemPrompt)
                        .toolConfig(toolConfig)
                        .inferenceConfig(InferenceConfiguration.builder()
                                .maxTokens(4096)
                                .temperature(0.2f)
                                .topP(0.9f)
                                .build())
                        .build());
            } catch (Exception e) {
                log.error("Converse API call failed at iteration {}", iteration, e);
                return "Agent failed: " + e.getMessage();
            }

            Message assistantMessage = response.output().message();
            messages.add(assistantMessage);

            StopReason stopReason = response.stopReason();
            log.info("Stop reason: {}", stopReason);

            for (ContentBlock block : assistantMessage.content()) {
                if (block.text() != null) {
                    log.info("Agent says: {}", truncate(block.text(), 200));
                }
            }

            if (stopReason == StopReason.END_TURN || stopReason == StopReason.MAX_TOKENS) {
                String finalText = assistantMessage.content().stream()
                        .filter(b -> b.text() != null)
                        .map(ContentBlock::text)
                        .collect(Collectors.joining("\n"));
                log.info("Agent completed after {} iterations", iteration);
                return finalText;
            }

            if (stopReason == StopReason.TOOL_USE) {
                List<ContentBlock> toolResults = executeToolCallsInParallel(assistantMessage.content());
                messages.add(Message.builder()
                        .role(ConversationRole.USER)
                        .content(toolResults)
                        .build());
            }
        }

        log.warn("Agent reached max iterations ({})", MAX_ITERATIONS);
        return "Agent reached maximum iterations without completing.";
    }

    /**
     * Execute ALL tool calls from the assistant's response IN PARALLEL.
     * Each tool call is submitted to a thread pool and results are collected
     * in the same order as the original tool_use blocks.
     */
    private List<ContentBlock> executeToolCallsInParallel(List<ContentBlock> assistantContent) {
        // Collect all tool use blocks
        List<ToolUseBlock> toolCalls = assistantContent.stream()
                .filter(b -> b.toolUse() != null)
                .map(ContentBlock::toolUse)
                .collect(Collectors.toList());

        if (toolCalls.isEmpty()) return List.of();

        log.info("Executing {} tool call(s) in parallel", toolCalls.size());

        // Submit all tool executions to the thread pool
        List<Future<ContentBlock>> futures = new ArrayList<>();
        for (ToolUseBlock toolUse : toolCalls) {
            futures.add(toolExecutor.submit(() -> executeSingleTool(toolUse)));
        }

        // Collect results in order
        List<ContentBlock> results = new ArrayList<>();
        for (int i = 0; i < futures.size(); i++) {
            try {
                ContentBlock result = futures.get(i).get(5, TimeUnit.MINUTES);
                results.add(result);
            } catch (TimeoutException e) {
                log.error("Tool call timed out: {}", toolCalls.get(i).name());
                results.add(errorResult(toolCalls.get(i).toolUseId(),
                        "Tool execution timed out after 5 minutes"));
            } catch (Exception e) {
                log.error("Tool call failed: {}", toolCalls.get(i).name(), e);
                results.add(errorResult(toolCalls.get(i).toolUseId(),
                        "Tool execution failed: " + e.getMessage()));
            }
        }

        return results;
    }

    private ContentBlock executeSingleTool(ToolUseBlock toolUse) {
        String toolName = toolUse.name();
        String toolUseId = toolUse.toolUseId();
        Document toolInput = toolUse.input();

        log.info("Tool call: {} (id: {})", toolName, toolUseId);

        String resultText = toolRegistry.execute(toolName, toolInput);

        if (resultText != null && resultText.length() > 20000) {
            resultText = resultText.substring(0, 20000) + "...[truncated]";
        }

        log.info("Tool {} completed ({} chars)", toolName,
                resultText != null ? resultText.length() : 0);

        return ContentBlock.fromToolResult(ToolResultBlock.builder()
                .toolUseId(toolUseId)
                .content(List.of(ToolResultContentBlock.builder()
                        .text(resultText != null ? resultText : "")
                        .build()))
                .build());
    }

    private ContentBlock errorResult(String toolUseId, String error) {
        return ContentBlock.fromToolResult(ToolResultBlock.builder()
                .toolUseId(toolUseId)
                .status(ToolResultStatus.ERROR)
                .content(List.of(ToolResultContentBlock.builder()
                        .text(error)
                        .build()))
                .build());
    }

    private static String truncate(String s, int maxLen) {
        return s.length() <= maxLen ? s : s.substring(0, maxLen) + "...";
    }
}
