package com.example.workbooktools;

import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import io.modelcontextprotocol.spec.McpSchema.ToolAnnotations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class WorkbookToolsTest {

    @Test
    void getGreetingReturnsStructuredResponse() {
        SyncToolSpecification spec = WorkbookTools.getGreetingTool();
        CallToolResult result = spec.callHandler().apply(null, new CallToolRequest("get_greeting", Map.of("name", "QA Engineer")));

        assertFalse(Boolean.TRUE.equals(result.isError()));
        assertTrue(((TextContent) result.content().get(0)).text().contains("Hello, QA Engineer!"));

        @SuppressWarnings("unchecked")
        Map<String, Object> structured = (Map<String, Object>) result.structuredContent();
        assertEquals("workbook-tools", structured.get("server"));
        assertTrue(String.valueOf(structured.get("greeting")).contains("QA Engineer"));
    }

    @Test
    void generateListAndClearWorkbookLifecycle(@TempDir Path tempDir) {
        WorkbookGenerator generator = new WorkbookGenerator();
        SyncToolSpecification generate = WorkbookTools.generateWorkbookTool(generator, tempDir);
        SyncToolSpecification list = WorkbookTools.listWorkbooksTool(tempDir);
        SyncToolSpecification clear = WorkbookTools.clearWorkbooksTool(tempDir);

        Map<String, Object> genArgs = Map.of(
                "fileName", "test_check.xlsx",
                "rowCount", 5,
                "seed", 42,
                "columns", List.of(
                        Map.of("header", "Id", "type", "integer", "min", 1, "max", 10),
                        Map.of("header", "Status", "type", "choice", "options", List.of("Open", "Closed"))
                )
        );

        CallToolResult genResult = generate.callHandler().apply(null, new CallToolRequest("generate_workbook", genArgs));
        assertFalse(Boolean.TRUE.equals(genResult.isError()));
        assertTrue(Files.isRegularFile(tempDir.resolve("test_check.xlsx")));

        @SuppressWarnings("unchecked")
        Map<String, Object> genStructured = (Map<String, Object>) genResult.structuredContent();
        assertEquals("test_check.xlsx", genStructured.get("fileName"));
        assertEquals(5, genStructured.get("rowCount"));
        assertEquals(2, genStructured.get("columnCount"));
        assertEquals(42L, genStructured.get("seed"));

        // list_workbooks should report the newly created file
        CallToolResult listResult = list.callHandler().apply(null, new CallToolRequest("list_workbooks", Map.of()));
        assertFalse(Boolean.TRUE.equals(listResult.isError()));
        @SuppressWarnings("unchecked")
        Map<String, Object> listStructured = (Map<String, Object>) listResult.structuredContent();
        assertEquals(1, listStructured.get("count"));

        // clear_workbooks should delete it cleanly
        CallToolResult clearResult = clear.callHandler().apply(null, new CallToolRequest("clear_workbooks", Map.of("fileName", "test_check.xlsx")));
        assertFalse(Boolean.TRUE.equals(clearResult.isError()));
        assertFalse(Files.exists(tempDir.resolve("test_check.xlsx")));
    }

    @Test
    void generateWorkbookRejectsNegativeInputsGracefully(@TempDir Path tempDir) {
        SyncToolSpecification generate = WorkbookTools.generateWorkbookTool(new WorkbookGenerator(), tempDir);

        // rowCount = 0
        CallToolResult zeroRows = generate.callHandler().apply(null, new CallToolRequest("generate_workbook", Map.of(
                "fileName", "bad.xlsx",
                "rowCount", 0,
                "columns", List.of(Map.of("header", "Id", "type", "integer", "min", 1, "max", 10))
        )));
        assertTrue(Boolean.TRUE.equals(zeroRows.isError()));
        assertTrue(((TextContent) zeroRows.content().get(0)).text().startsWith("Invalid argument:"));

        // inverted range min > max
        CallToolResult invertedRange = generate.callHandler().apply(null, new CallToolRequest("generate_workbook", Map.of(
                "fileName", "bad.xlsx",
                "rowCount", 5,
                "columns", List.of(Map.of("header", "Id", "type", "integer", "min", 20, "max", 10))
        )));
        assertTrue(Boolean.TRUE.equals(invertedRange.isError()));
        assertTrue(((TextContent) invertedRange.content().get(0)).text().contains("min must be <= max"));

        // unknown column type
        CallToolResult unknownType = generate.callHandler().apply(null, new CallToolRequest("generate_workbook", Map.of(
                "fileName", "bad.xlsx",
                "rowCount", 5,
                "columns", List.of(Map.of("header", "X", "type", "unknown"))
        )));
        assertTrue(Boolean.TRUE.equals(unknownType.isError()));
        assertTrue(((TextContent) unknownType.content().get(0)).text().contains("Unknown column type"));

        // path traversal attempt
        CallToolResult traversal = generate.callHandler().apply(null, new CallToolRequest("generate_workbook", Map.of(
                "fileName", "../escape.xlsx",
                "rowCount", 5,
                "columns", List.of(Map.of("header", "X", "type", "text"))
        )));
        assertTrue(Boolean.TRUE.equals(traversal.isError()));
    }

    @Test
    void allToolsExposeExplicitAnnotations(@TempDir Path tempDir) {
        WorkbookGenerator generator = new WorkbookGenerator();

        assertAnnotations(WorkbookTools.getGreetingTool().tool().annotations(), true, false, true, false);
        assertAnnotations(WorkbookTools.listWorkbooksTool(tempDir).tool().annotations(), true, false, true, false);
        assertAnnotations(WorkbookTools.generateWorkbookTool(generator, tempDir).tool().annotations(), false, false, false, false);
        assertAnnotations(WorkbookTools.clearWorkbooksTool(tempDir).tool().annotations(), false, true, true, false);
    }

    private static void assertAnnotations(
            ToolAnnotations annotations,
            boolean expectedReadOnly,
            boolean expectedDestructive,
            boolean expectedIdempotent,
            boolean expectedOpenWorld
    ) {
        assertNotNull(annotations, "Tool annotations must not be null");
        assertEquals(expectedReadOnly, annotations.readOnlyHint());
        assertEquals(expectedDestructive, annotations.destructiveHint());
        assertEquals(expectedIdempotent, annotations.idempotentHint());
        assertEquals(expectedOpenWorld, annotations.openWorldHint());
    }
}
