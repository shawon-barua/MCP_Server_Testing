package com.example.workbooktools;

import io.modelcontextprotocol.server.McpServerFeatures.SyncResourceSpecification;
import io.modelcontextprotocol.server.McpServerFeatures.SyncResourceTemplateSpecification;
import io.modelcontextprotocol.spec.McpError;
import io.modelcontextprotocol.spec.McpSchema.ErrorCodes;
import io.modelcontextprotocol.spec.McpSchema.ReadResourceRequest;
import io.modelcontextprotocol.spec.McpSchema.ReadResourceResult;
import io.modelcontextprotocol.spec.McpSchema.TextResourceContents;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WorkbookResourcesTest {

    @Test
    void columnSpecResourceReturnsJsonSchema() {
        SyncResourceSpecification spec = WorkbookResources.columnSpecResource();
        ReadResourceResult result = spec.readHandler().apply(null, new ReadResourceRequest(WorkbookResources.COLUMN_SPEC_URI));

        assertEquals(1, result.contents().size());
        TextResourceContents content = (TextResourceContents) result.contents().get(0);
        assertEquals("application/json", content.mimeType());
        assertTrue(content.text().contains("\"columnTypes\""));
        assertTrue(content.text().contains("\"blankProbability\""));
    }

    @Test
    void workbookCsvTemplateReadsGeneratedWorkbook(@TempDir Path tempDir) throws IOException {
        WorkbookGenerator generator = new WorkbookGenerator();
        byte[] bytes = generator.generate(
                List.of("Order ID", "Status"),
                List.of(List.of("1001", "Shipped"), List.of("1002", "Pending"))
        );
        generator.writeToFile(bytes, tempDir.resolve("orders.xlsx"));

        SyncResourceTemplateSpecification template = WorkbookResources.workbookCsvTemplate(tempDir);
        ReadResourceResult result = template.readHandler().apply(
                null,
                new ReadResourceRequest("workbook-tools://workbooks/orders.xlsx")
        );

        TextResourceContents content = (TextResourceContents) result.contents().get(0);
        assertEquals("text/csv", content.mimeType());
        assertEquals("Order ID,Status\n1001,Shipped\n1002,Pending", content.text());
    }

    @Test
    void workbookCsvTemplateReturnsResourceNotFoundForMissingOrUnsafeFiles(@TempDir Path tempDir) {
        SyncResourceTemplateSpecification template = WorkbookResources.workbookCsvTemplate(tempDir);

        McpError missing = assertThrows(McpError.class, () ->
                template.readHandler().apply(null, new ReadResourceRequest("workbook-tools://workbooks/missing.xlsx"))
        );
        assertEquals(ErrorCodes.RESOURCE_NOT_FOUND, missing.getJsonRpcError().code());
        assertTrue(missing.getJsonRpcError().message().contains("Workbook not found: missing.xlsx"));

        McpError traversal = assertThrows(McpError.class, () ->
                template.readHandler().apply(null, new ReadResourceRequest("workbook-tools://workbooks/..%2Fsecret.xlsx"))
        );
        assertEquals(ErrorCodes.RESOURCE_NOT_FOUND, traversal.getJsonRpcError().code());
    }
}
