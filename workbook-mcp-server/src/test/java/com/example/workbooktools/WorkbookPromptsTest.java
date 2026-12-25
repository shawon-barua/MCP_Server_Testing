package com.example.workbooktools;

import io.modelcontextprotocol.server.McpServerFeatures.SyncPromptSpecification;
import io.modelcontextprotocol.spec.McpSchema.GetPromptRequest;
import io.modelcontextprotocol.spec.McpSchema.GetPromptResult;
import io.modelcontextprotocol.spec.McpSchema.Role;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class WorkbookPromptsTest {

    @Test
    void designWorkbookInjectsArgumentsIntoFiveStepGuide() {
        SyncPromptSpecification spec = WorkbookPrompts.designWorkbookPrompt();
        GetPromptResult result = spec.promptHandler().apply(
                null,
                new GetPromptRequest("design_workbook", Map.of("description", "monthly sales", "rowCount", "25"))
        );

        assertEquals(1, result.messages().size());
        assertEquals(Role.USER, result.messages().get(0).role());
        String text = ((TextContent) result.messages().get(0).content()).text();
        assertTrue(text.contains("monthly sales"));
        assertTrue(text.contains("25"));
        assertTrue(text.contains("workbook-tools://schema/column-spec"));
        assertTrue(text.contains("generate_workbook"));
        assertTrue(text.contains("list_workbooks"));
    }

    @Test
    void designWorkbookHandlesMissingArgumentsCleanly() {
        SyncPromptSpecification spec = WorkbookPrompts.designWorkbookPrompt();
        GetPromptResult result = spec.promptHandler().apply(
                null,
                new GetPromptRequest("design_workbook", Map.of("description", "comprehensive"))
        );

        String text = ((TextContent) result.messages().get(0).content()).text();
        assertTrue(text.contains("comprehensive"));
        assertTrue(text.contains("Target row count: (not provided)"));
        assertFalse(text.contains("null"));
    }

    @Test
    void reviewWorkbookEnforcesMcpOnlyWorkflowAndNoShellThrashing() {
        SyncPromptSpecification spec = WorkbookPrompts.reviewWorkbookPrompt();
        GetPromptResult result = spec.promptHandler().apply(
                null,
                new GetPromptRequest("review_workbook", Map.of("fileName", "comprehensive-workbook.xlsx"))
        );

        String text = ((TextContent) result.messages().get(0).content()).text();
        assertTrue(text.contains("workbook-tools://workbooks/comprehensive-workbook.xlsx"));
        assertTrue(text.contains("list_workbooks"));
        assertTrue(text.contains("PASS or FAIL"));
        assertTrue(text.contains("no Python, no Node, no bash"));
    }

    @Test
    void reviewWorkbookHandlesBlankFileNameGracefully() {
        SyncPromptSpecification spec = WorkbookPrompts.reviewWorkbookPrompt();
        GetPromptResult result = spec.promptHandler().apply(
                null,
                new GetPromptRequest("review_workbook", Map.of())
        );

        String text = ((TextContent) result.messages().get(0).content()).text();
        assertTrue(text.contains("Review the generated workbook (not provided) for data quality."));
    }
}
