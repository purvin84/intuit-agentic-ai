package com.intuit.marketing.trends.agent.tool;

import software.amazon.awssdk.core.document.Document;

/**
 * Interface for tools available to the AI Agent.
 * Each tool declares its name, description, and JSON input schema for the
 * Bedrock Converse API tool-use protocol. The agent (LLM) decides which
 * tools to invoke and in what order to accomplish its task.
 */
public interface AgentTool {

    /** Unique tool name used in the Converse API tool spec. */
    String name();

    /** Human-readable description that helps the LLM understand when to use this tool. */
    String description();

    /**
     * JSON Schema describing the tool's input parameters.
     * Returned as an AWS SDK Document matching the JSON Schema spec
     * (type, properties, required, etc.).
     */
    Document inputSchema();

    /**
     * Execute the tool with the given input and return a text result.
     * The input Document matches the schema declared by {@link #inputSchema()}.
     * The returned string is fed back to the LLM as a tool result.
     */
    String execute(Document input);
}
