package com.example.workbooktools;

import io.modelcontextprotocol.server.McpServerFeatures.SyncResourceSpecification;
import io.modelcontextprotocol.server.McpServerFeatures.SyncResourceTemplateSpecification;
import io.modelcontextprotocol.spec.McpError;
import io.modelcontextprotocol.spec.McpSchema.ErrorCodes;
import io.modelcontextprotocol.spec.McpSchema.ReadResourceResult;
import io.modelcontextprotocol.spec.McpSchema.Resource;
import io.modelcontextprotocol.spec.McpSchema.ResourceTemplate;
import io.modelcontextprotocol.spec.McpSchema.TextResourceContents;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * MCP Resources &amp; Resource Templates (Application-Controlled Read-Only Context):
 * <ul>
 *   <li>{@code workbook-tools://schema/column-spec} — JSON schema &amp; examples for {@link ColumnSpec}</li>
 *   <li>{@code workbook-tools://info/server-capabilities} — architecture overview of Tools, Resources, and Prompts</li>
 *   <li>{@code workbook-tools://workbooks/{fileName}} — reads a generated .xlsx workbook as CSV text</li>
 * </ul>
 */
public final class WorkbookResources {

    public static final String COLUMN_SPEC_URI = "workbook-tools://schema/column-spec";
    public static final String SERVER_INFO_URI = "workbook-tools://info/server-capabilities";
    public static final String WORKBOOK_URI_PREFIX = "workbook-tools://workbooks/";
    public static final String WORKBOOK_URI_TEMPLATE = WORKBOOK_URI_PREFIX + "{fileName}";

    private static final String COLUMN_SPEC_JSON = """
            {
              "$schema": "https://json-schema.org/draft/2020-12/schema",
              "title": "Workbook ColumnSpec Reference",
              "description": "Supported column types for the generate_workbook MCP tool.",
              "columnTypes": [
                {
                  "type": "text",
                  "description": "Two-word placeholder strings sampled from DEFAULT_WORDS or a custom words list.",
                  "requiredFields": ["header", "type"],
                  "optionalFields": ["words", "blankProbability"],
                  "example": { "header": "Customer Name", "type": "text", "words": ["Acme", "Globex", "Initech", "Northwind"] }
                },
                {
                  "type": "integer",
                  "description": "Whole numbers sampled uniformly from [min, max] (inclusive).",
                  "requiredFields": ["header", "type", "min", "max"],
                  "optionalFields": ["blankProbability"],
                  "constraints": "min <= max",
                  "example": { "header": "Order ID", "type": "integer", "min": 1000, "max": 9999 }
                },
                {
                  "type": "decimal",
                  "description": "Two-decimal-place numbers sampled uniformly from [min, max].",
                  "requiredFields": ["header", "type", "min", "max"],
                  "optionalFields": ["blankProbability"],
                  "constraints": "min <= max",
                  "example": { "header": "Total USD", "type": "decimal", "min": 10.0, "max": 2500.0 }
                },
                {
                  "type": "date",
                  "description": "ISO-8601 dates (YYYY-MM-DD) sampled uniformly from [start, end] (inclusive).",
                  "requiredFields": ["header", "type", "start", "end"],
                  "optionalFields": ["blankProbability"],
                  "constraints": "start <= end",
                  "example": { "header": "Order Date", "type": "date", "start": "2026-01-01", "end": "2026-12-31" }
                },
                {
                  "type": "choice",
                  "description": "Categorical values sampled uniformly from options.",
                  "requiredFields": ["header", "type", "options"],
                  "optionalFields": ["blankProbability"],
                  "constraints": "options must be non-empty",
                  "example": { "header": "Status", "type": "choice", "options": ["Pending", "Shipped", "Delivered", "Cancelled"] }
                }
              ],
              "nullableOption": {
                "field": "blankProbability",
                "range": "0.0 to 1.0",
                "description": "Optional field supported on any column type to leave cells blank at the specified rate."
              },
              "reproducibility": {
                "field": "seed",
                "description": "Pass an integer seed (e.g. 42) to generate_workbook to produce byte-equivalent data across runs for visual regression testing."
              }
            }
            """;

    private WorkbookResources() {
    }

    /**
     * Static Resource 1: Exposes the ColumnSpec JSON schema so clients/models know exact column syntax before calling generate_workbook.
     */
    public static SyncResourceSpecification columnSpecResource() {
        Resource resource = Resource.builder(COLUMN_SPEC_URI, "column-spec")
                .title("Column Specification Schema")
                .description("JSON reference of all supported ColumnSpec types, constraints, and examples for generate_workbook.")
                .mimeType("application/json")
                .build();

        return new SyncResourceSpecification(resource, (exchange, request) ->
                new ReadResourceResult(List.of(
                        new TextResourceContents(COLUMN_SPEC_URI, "application/json", COLUMN_SPEC_JSON)
                ))
        );
    }

    /**
     * Static Resource 2: Exposes server capabilities and MCP primitive breakdown (Tools, Resources, Prompts).
     */
    public static SyncResourceSpecification serverCapabilitiesResource(Path outputDir) {
        Resource resource = Resource.builder(SERVER_INFO_URI, "server-capabilities")
                .title("Server Capabilities & Primitive Map")
                .description("Overview of workbook-tools MCP server configuration, output directory, and MCP primitives.")
                .mimeType("application/json")
                .build();

        return new SyncResourceSpecification(resource, (exchange, request) -> {
            String escapedDir = outputDir.toAbsolutePath().toString().replace("\\", "\\\\");
            String payload = """
                    {
                      "server": "%s",
                      "version": "%s",
                      "outputDirectory": "%s",
                      "primitives": {
                        "tools": {
                          "controlledBy": "model",
                          "items": ["get_greeting", "generate_workbook", "list_workbooks", "clear_workbooks"]
                        },
                        "resources": {
                          "controlledBy": "application",
                          "static": ["%s", "%s"],
                          "templates": ["%s"]
                        },
                        "prompts": {
                          "controlledBy": "user",
                          "items": ["design_workbook", "review_workbook"]
                        }
                      }
                    }
                    """.formatted(
                    WorkbookMcpServer.SERVER_NAME,
                    WorkbookMcpServer.SERVER_VERSION,
                    escapedDir,
                    COLUMN_SPEC_URI,
                    SERVER_INFO_URI,
                    WORKBOOK_URI_TEMPLATE
            );

            return new ReadResourceResult(List.of(
                    new TextResourceContents(SERVER_INFO_URI, "application/json", payload)
            ));
        });
    }

    /**
     * Resource Template: Reads any generated .xlsx file in {@code outputDir} as CSV text via {@code workbook-tools://workbooks/{fileName}}.
     */
    public static SyncResourceTemplateSpecification workbookCsvTemplate(Path outputDir) {
        ResourceTemplate template = ResourceTemplate.builder(WORKBOOK_URI_TEMPLATE, "workbook-csv")
                .title("Generated Workbook (CSV)")
                .description("Reads the first sheet of a generated .xlsx workbook as CSV text for inspection and data-quality review.")
                .mimeType("text/csv")
                .build();

        return new SyncResourceTemplateSpecification(template, (exchange, request) -> {
            String uri = request.uri();
            if (uri == null || !uri.startsWith(WORKBOOK_URI_PREFIX)) {
                throw resourceNotFound("Unsupported workbook resource URI: " + uri);
            }

            String encodedName = uri.substring(WORKBOOK_URI_PREFIX.length());
            String rawFileName = URLDecoder.decode(encodedName, StandardCharsets.UTF_8).trim();
            if (rawFileName.isEmpty() || rawFileName.contains("/") || rawFileName.contains("\\") || rawFileName.contains("..")) {
                throw resourceNotFound("Invalid workbook file name: " + rawFileName);
            }

            String fileName = rawFileName.toLowerCase().endsWith(".xlsx") ? rawFileName : rawFileName + ".xlsx";
            Path target;
            try {
                target = WorkbookTools.resolveSafePath(outputDir, fileName);
            } catch (IllegalArgumentException e) {
                throw resourceNotFound("Workbook not found: " + rawFileName);
            }

            if (!Files.isRegularFile(target)) {
                throw resourceNotFound("Workbook not found: " + fileName);
            }

            try {
                String csv = WorkbookCsvReader.toCsv(target);
                return new ReadResourceResult(List.of(
                        new TextResourceContents(uri, "text/csv", csv)
                ));
            } catch (IOException e) {
                throw McpError.builder(ErrorCodes.INTERNAL_ERROR)
                        .message("Failed to read workbook '" + fileName + "': " + e.getMessage())
                        .build();
            }
        });
    }

    private static McpError resourceNotFound(String message) {
        return McpError.builder(ErrorCodes.RESOURCE_NOT_FOUND)
                .message(message)
                .build();
    }
}
