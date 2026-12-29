package com.example.workbooktools;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.ServerParameters;
import io.modelcontextprotocol.client.transport.StdioClientTransport;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.GetPromptRequest;
import io.modelcontextprotocol.spec.McpSchema.GetPromptResult;
import io.modelcontextprotocol.spec.McpSchema.InitializeResult;
import io.modelcontextprotocol.spec.McpSchema.ListPromptsResult;
import io.modelcontextprotocol.spec.McpSchema.ListResourceTemplatesResult;
import io.modelcontextprotocol.spec.McpSchema.ListResourcesResult;
import io.modelcontextprotocol.spec.McpSchema.ListToolsResult;
import io.modelcontextprotocol.spec.McpSchema.ReadResourceRequest;
import io.modelcontextprotocol.spec.McpSchema.ReadResourceResult;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import io.modelcontextprotocol.spec.McpSchema.TextResourceContents;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Full end-to-end MCP JSON-RPC integration test:
 * spawns {@link WorkbookMcpServer} over real stdio and exercises Tools, Resources,
 * Resource Templates, and Prompts through the official {@link McpSyncClient}.
 */
class WorkbookMcpProtocolIntegrationTest {

    @Test
    void fullStdioClientServerHandshakeAndAllThreePrimitives(@TempDir Path tempDir) {
        String javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        String classpath = System.getProperty("java.class.path");

        ServerParameters params = ServerParameters.builder(javaBin)
                .args(
                        "-Dworkbook.output.dir=" + tempDir.toAbsolutePath(),
                        "-cp", classpath,
                        WorkbookMcpServer.class.getName()
                )
                .build();

        StdioClientTransport transport = new StdioClientTransport(params, McpJsonDefaults.getMapper());

        try (McpSyncClient client = McpClient.sync(transport)
                .requestTimeout(Duration.ofSeconds(15))
                .build()) {

            // 1. Initialize handshake & verify advertised capabilities
            InitializeResult init = client.initialize();
            assertEquals("workbook-tools", init.serverInfo().name());
            assertNotNull(init.capabilities().tools());
            assertNotNull(init.capabilities().resources());
            assertNotNull(init.capabilities().prompts());

            // 2. Discover and call Tools (and verify all 4 tools expose all 4 boolean hints)
            ListToolsResult tools = client.listTools();
            List<String> toolNames = tools.tools().stream().map(t -> t.name()).toList();
            assertTrue(toolNames.containsAll(List.of("get_greeting", "generate_workbook", "list_workbooks", "clear_workbooks")));
            for (var tool : tools.tools()) {
                assertNotNull(tool.annotations(), "Missing annotations on tool: " + tool.name());
                assertNotNull(tool.annotations().readOnlyHint(), "Missing readOnlyHint on tool: " + tool.name());
                assertNotNull(tool.annotations().destructiveHint(), "Missing destructiveHint on tool: " + tool.name());
                assertNotNull(tool.annotations().idempotentHint(), "Missing idempotentHint on tool: " + tool.name());
                assertNotNull(tool.annotations().openWorldHint(), "Missing openWorldHint on tool: " + tool.name());
            }

            CallToolResult genResult = client.callTool(new CallToolRequest("generate_workbook", Map.of(
                    "fileName", "e2e_orders.xlsx",
                    "rowCount", 3,
                    "seed", 42,
                    "columns", List.of(
                            Map.of("header", "Order ID", "type", "integer", "min", 100, "max", 999),
                            Map.of("header", "Status", "type", "choice", "options", List.of("Pending", "Shipped"))
                    )
            )));
            assertFalse(Boolean.TRUE.equals(genResult.isError()));

            // 3. Discover and read Static Resources + Resource Templates
            ListResourcesResult resources = client.listResources();
            assertTrue(resources.resources().stream().anyMatch(r -> r.uri().equals(WorkbookResources.COLUMN_SPEC_URI)));

            ListResourceTemplatesResult templates = client.listResourceTemplates();
            assertTrue(templates.resourceTemplates().stream().anyMatch(t -> t.uriTemplate().equals(WorkbookResources.WORKBOOK_URI_TEMPLATE)));

            ReadResourceResult csvRes = client.readResource(new ReadResourceRequest("workbook-tools://workbooks/e2e_orders.xlsx"));
            String csvText = ((TextResourceContents) csvRes.contents().get(0)).text();
            String[] lines = csvText.split("\n");
            assertEquals("Order ID,Status", lines[0]);
            assertEquals(4, lines.length, "Expected 1 header line + 3 data lines");

            // 4. Discover and expand Prompts
            ListPromptsResult prompts = client.listPrompts();
            List<String> promptNames = prompts.prompts().stream().map(p -> p.name()).toList();
            assertTrue(promptNames.containsAll(List.of("design_workbook", "review_workbook")));

            GetPromptResult reviewPrompt = client.getPrompt(
                    new GetPromptRequest("review_workbook", Map.of("fileName", "e2e_orders.xlsx"))
            );
            String promptText = ((TextContent) reviewPrompt.messages().get(0).content()).text();
            assertTrue(promptText.contains("workbook-tools://workbooks/e2e_orders.xlsx"));
        }
    }
}
