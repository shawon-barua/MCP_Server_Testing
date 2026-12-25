package com.example.workbooktools;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.server.transport.StdioServerTransportProvider;
import io.modelcontextprotocol.spec.McpSchema.ServerCapabilities;
import io.modelcontextprotocol.spec.McpServerTransportProvider;

import java.io.InputStream;
import java.io.PrintStream;
import java.nio.file.Path;

/**
 * Entry point for the {@code workbook-tools} MCP server.
 * <p>
 * Communicates over standard input/output (stdio) using newline-delimited JSON-RPC,
 * exposing all three MCP server primitives:
 * <ul>
 *   <li><b>Tools</b> (model-controlled): {@code get_greeting}, {@code generate_workbook}, {@code list_workbooks}, {@code clear_workbooks}</li>
 *   <li><b>Resources &amp; Templates</b> (application-controlled): {@code workbook-tools://schema/column-spec},
 *       {@code workbook-tools://info/server-capabilities}, {@code workbook-tools://workbooks/{fileName}}</li>
 *   <li><b>Prompts</b> (user-controlled): {@code design_workbook}, {@code review_workbook}</li>
 * </ul>
 */
public final class WorkbookMcpServer {

    public static final String SERVER_NAME = "workbook-tools";
    public static final String SERVER_VERSION = "0.0.1";
    public static final String DEFAULT_OUTPUT_DIR = "generated-workbooks";

    private WorkbookMcpServer() {
    }

    public static void main(String[] args) {
        // Reserve the real stdout exclusively for MCP JSON-RPC frames and route any stray System.out to stderr
        InputStream protocolIn = System.in;
        PrintStream protocolOut = System.out;
        System.setOut(System.err);

        Path outputDir = resolveOutputDirectory();
        StdioServerTransportProvider transportProvider =
                new StdioServerTransportProvider(McpJsonDefaults.getMapper(), protocolIn, protocolOut);

        McpSyncServer server = createServer(transportProvider, outputDir);

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                server.closeGracefully();
            } catch (Exception ignored) {
                // Best-effort graceful shutdown when host closes stdio pipe
            }
        }));
    }

    /**
     * Builds and wires an {@link McpSyncServer} with all workbook tools, resources, and prompts.
     * Separated from {@link #main(String[])} so integration tests can inject custom transports and temp directories.
     */
    public static McpSyncServer createServer(McpServerTransportProvider transportProvider, Path outputDir) {
        WorkbookGenerator generator = new WorkbookGenerator();

        McpSyncServer server = McpServer.sync(transportProvider)
                .serverInfo(SERVER_NAME, SERVER_VERSION)
                .capabilities(ServerCapabilities.builder()
                        .tools(true)
                        .resources(false, false)
                        .prompts(false)
                        .build())
                .build();

        // 1. Tools (Model-Controlled Actions)
        server.addTool(WorkbookTools.getGreetingTool());
        server.addTool(WorkbookTools.generateWorkbookTool(generator, outputDir));
        server.addTool(WorkbookTools.listWorkbooksTool(outputDir));
        server.addTool(WorkbookTools.clearWorkbooksTool(outputDir));

        // 2. Resources & Resource Templates (Application-Controlled Read-Only Context)
        server.addResource(WorkbookResources.columnSpecResource());
        server.addResource(WorkbookResources.serverCapabilitiesResource(outputDir));
        server.addResourceTemplate(WorkbookResources.workbookCsvTemplate(outputDir));

        // 3. Prompts (User-Controlled Reusable Templates)
        server.addPrompt(WorkbookPrompts.designWorkbookPrompt());
        server.addPrompt(WorkbookPrompts.reviewWorkbookPrompt());

        return server;
    }

    static Path resolveOutputDirectory() {
        String configured = System.getProperty("workbook.output.dir");
        if (configured == null || configured.isBlank()) {
            configured = System.getenv("WORKBOOK_OUTPUT_DIR");
        }
        if (configured == null || configured.isBlank()) {
            configured = DEFAULT_OUTPUT_DIR;
        }
        return Path.of(configured).toAbsolutePath().normalize();
    }
}
