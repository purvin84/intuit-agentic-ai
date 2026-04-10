package com.intuit.marketing.trends.agent.tool;

import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.core.document.Document;
import software.amazon.awssdk.services.bedrockruntime.model.Tool;
import software.amazon.awssdk.services.bedrockruntime.model.ToolConfiguration;
import software.amazon.awssdk.services.bedrockruntime.model.ToolInputSchema;
import software.amazon.awssdk.services.bedrockruntime.model.ToolSpecification;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Registry that manages all agent tools. Converts tool definitions into the
 * Bedrock Converse API ToolConfiguration format and dispatches tool execution
 * requests from the agentic loop.
 */
@Slf4j
public class ToolRegistry {

    private final Map<String, AgentTool> tools = new LinkedHashMap<>();

    public void register(AgentTool tool) {
        tools.put(tool.name(), tool);
        log.info("Registered agent tool: {}", tool.name());
    }

    /**
     * Build the Bedrock ToolConfiguration from all registered tools.
     */
    public ToolConfiguration toToolConfiguration() {
        List<Tool> bedrockTools = tools.values().stream()
                .map(this::toBedrockTool)
                .collect(Collectors.toList());

        return ToolConfiguration.builder()
                .tools(bedrockTools)
                .build();
    }

    /**
     * Execute a tool by name with the given input Document.
     *
     * @return the tool result text, or an error message if the tool is not found
     */
    public String execute(String toolName, Document input) {
        AgentTool tool = tools.get(toolName);
        if (tool == null) {
            String error = "Unknown tool: " + toolName;
            log.error(error);
            return error;
        }

        log.info("Executing tool: {} with input keys: {}", toolName,
                input != null && input.isMap() ? input.asMap().keySet() : "null");

        try {
            String result = tool.execute(input);
            log.info("Tool {} completed. Result length: {} chars", toolName,
                    result != null ? result.length() : 0);
            return result;
        } catch (Exception e) {
            String error = String.format("Tool %s failed: %s", toolName, e.getMessage());
            log.error(error, e);
            return error;
        }
    }

    public Set<String> getToolNames() {
        return Collections.unmodifiableSet(tools.keySet());
    }

    private Tool toBedrockTool(AgentTool agentTool) {
        return Tool.builder()
                .toolSpec(ToolSpecification.builder()
                        .name(agentTool.name())
                        .description(agentTool.description())
                        .inputSchema(ToolInputSchema.builder()
                                .json(agentTool.inputSchema())
                                .build())
                        .build())
                .build();
    }
}
