package com.intuit.marketing.trends.agent.tool;

import org.junit.jupiter.api.Test;
import software.amazon.awssdk.core.document.Document;
import software.amazon.awssdk.services.bedrockruntime.model.ToolConfiguration;

import static org.junit.jupiter.api.Assertions.*;

class ToolRegistryTest {

    @Test
    void registerAndExecute() {
        ToolRegistry registry = new ToolRegistry();
        registry.register(new StubTool("greet", "Says hello", "Hello from greet!"));
        registry.register(new StubTool("farewell", "Says bye", "Goodbye!"));

        assertEquals(2, registry.getToolNames().size());
        assertTrue(registry.getToolNames().contains("greet"));
        assertTrue(registry.getToolNames().contains("farewell"));

        String result = registry.execute("greet", Document.mapBuilder().build());
        assertEquals("Hello from greet!", result);
    }

    @Test
    void unknownToolReturnsError() {
        ToolRegistry registry = new ToolRegistry();
        String result = registry.execute("nonexistent", Document.mapBuilder().build());
        assertTrue(result.contains("Unknown tool"));
    }

    @Test
    void toToolConfigurationProducesValidConfig() {
        ToolRegistry registry = new ToolRegistry();
        registry.register(new StubTool("test_tool", "Test description", "result"));

        ToolConfiguration config = registry.toToolConfiguration();
        assertNotNull(config);
        assertEquals(1, config.tools().size());
        assertEquals("test_tool", config.tools().get(0).toolSpec().name());
    }

    @Test
    void toolExceptionReturnedAsErrorString() {
        ToolRegistry registry = new ToolRegistry();
        registry.register(new AgentTool() {
            @Override public String name() { return "failing"; }
            @Override public String description() { return "Always fails"; }
            @Override public Document inputSchema() {
                return Document.mapBuilder().putString("type", "object").build();
            }
            @Override public String execute(Document input) {
                throw new RuntimeException("Boom!");
            }
        });

        String result = registry.execute("failing", Document.mapBuilder().build());
        assertTrue(result.contains("Boom!"));
        assertTrue(result.contains("failed"));
    }

    /** Minimal tool stub for testing. */
    static class StubTool implements AgentTool {
        private final String name;
        private final String desc;
        private final String result;

        StubTool(String name, String desc, String result) {
            this.name = name;
            this.desc = desc;
            this.result = result;
        }

        @Override public String name() { return name; }
        @Override public String description() { return desc; }
        @Override public Document inputSchema() {
            return Document.mapBuilder().putString("type", "object").build();
        }
        @Override public String execute(Document input) { return result; }
    }
}
