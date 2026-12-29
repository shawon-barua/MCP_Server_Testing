package com.example.workbooktools;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import io.modelcontextprotocol.spec.McpSchema.ToolAnnotations;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.Stream;

/**
 * MCP Tools (Model-Controlled Actions) exposed by the workbook-tools server:
 * <ul>
 *   <li>{@code get_greeting} — quick connectivity &amp; structured-response check</li>
 *   <li>{@code generate_workbook} — creates a deterministic or random .xlsx test workbook</li>
 *   <li>{@code list_workbooks} — lists generated .xlsx files with metadata</li>
 *   <li>{@code clear_workbooks} — deletes one or all generated .xlsx files</li>
 * </ul>
 */
public final class WorkbookTools {

    private static final McpJsonMapper JSON_MAPPER = McpJsonDefaults.getMapper();

    private WorkbookTools() {
    }

    /**
     * Tool 1: Simple greeting tool demonstrating typed inputSchema, outputSchema, and structuredContent.
     */
    public static SyncToolSpecification getGreetingTool() {
        String inputSchema = """
                {
                  "type": "object",
                  "properties": {
                    "name": {
                      "type": "string",
                      "description": "Name of the person or agent to greet (defaults to 'World')."
                    }
                  }
                }
                """;

        String outputSchema = """
                {
                  "type": "object",
                  "properties": {
                    "greeting": { "type": "string" },
                    "server": { "type": "string" }
                  },
                  "required": ["greeting", "server"]
                }
                """;

        Tool tool = Tool.builder("get_greeting")
                .title("Get Greeting")
                .description("Returns a friendly greeting to verify the workbook-tools MCP server is connected.")
                .inputSchema(JSON_MAPPER, inputSchema)
                .outputSchema(JSON_MAPPER, outputSchema)
                .annotations(ToolAnnotations.builder()
                        .title("Get Greeting")
                        .readOnlyHint(true)
                        .destructiveHint(false)
                        .idempotentHint(true)
                        .openWorldHint(false)
                        .build())
                .build();

        return new SyncToolSpecification(tool, (exchange, request) -> {
            Map<String, Object> args = request.arguments() != null ? request.arguments() : Map.of();
            String rawName = args.get("name") != null ? String.valueOf(args.get("name")).trim() : "";
            String name = rawName.isEmpty() ? "World" : rawName;
            String greeting = "Hello, " + name + "! The workbook-tools MCP server is ready.";

            Map<String, Object> structured = new LinkedHashMap<>();
            structured.put("greeting", greeting);
            structured.put("server", WorkbookMcpServer.SERVER_NAME);

            return CallToolResult.builder()
                    .addTextContent(greeting)
                    .structuredContent(structured)
                    .isError(false)
                    .build();
        });
    }

    /**
     * Tool 2: Generates an .xlsx workbook from typed column specifications into {@code outputDir}.
     */
    public static SyncToolSpecification generateWorkbookTool(WorkbookGenerator generator, Path outputDir) {
        String inputSchema = """
                {
                  "type": "object",
                  "properties": {
                    "fileName": {
                      "type": "string",
                      "description": "Target .xlsx filename (e.g., 'orders.xlsx'). Extension is appended if omitted."
                    },
                    "rowCount": {
                      "type": "integer",
                      "minimum": 1,
                      "maximum": 50000,
                      "description": "Number of data rows to generate (must be >= 1)."
                    },
                    "seed": {
                      "type": "integer",
                      "description": "Optional random seed for 100% reproducible test data across runs."
                    },
                    "columns": {
                      "type": "array",
                      "minItems": 1,
                      "description": "Column definitions. Read workbook-tools://schema/column-spec for full details.",
                      "items": {
                        "type": "object",
                        "properties": {
                          "header": { "type": "string", "description": "Column header title." },
                          "type": {
                            "type": "string",
                            "enum": ["text", "integer", "decimal", "date", "choice"],
                            "description": "Data generator type."
                          },
                          "words": {
                            "type": "array",
                            "items": { "type": "string" },
                            "description": "Optional custom word list for 'text' columns."
                          },
                          "min": { "type": "number", "description": "Minimum value for 'integer' or 'decimal'." },
                          "max": { "type": "number", "description": "Maximum value for 'integer' or 'decimal'." },
                          "start": { "type": "string", "description": "Start ISO-8601 date (YYYY-MM-DD) for 'date'." },
                          "end": { "type": "string", "description": "End ISO-8601 date (YYYY-MM-DD) for 'date'." },
                          "options": {
                            "type": "array",
                            "items": { "type": "string" },
                            "description": "Allowed values for 'choice' columns."
                          },
                          "blankProbability": {
                            "type": "number",
                            "minimum": 0.0,
                            "maximum": 1.0,
                            "description": "Optional probability (0.0 to 1.0) that a cell is left blank."
                          }
                        },
                        "required": ["header", "type"]
                      }
                    }
                  },
                  "required": ["fileName", "rowCount", "columns"]
                }
                """;

        String outputSchema = """
                {
                  "type": "object",
                  "properties": {
                    "fileName": { "type": "string" },
                    "filePath": { "type": "string" },
                    "resourceUri": { "type": "string" },
                    "rowCount": { "type": "integer" },
                    "columnCount": { "type": "integer" },
                    "headers": { "type": "array", "items": { "type": "string" } },
                    "seed": { "type": "integer" }
                  },
                  "required": ["fileName", "filePath", "resourceUri", "rowCount", "columnCount", "headers", "seed"]
                }
                """;

        Tool tool = Tool.builder("generate_workbook")
                .title("Generate Workbook")
                .description("Generates an .xlsx test workbook with typed column specifications and an optional fixed seed for reproducibility.")
                .inputSchema(JSON_MAPPER, inputSchema)
                .outputSchema(JSON_MAPPER, outputSchema)
                .annotations(ToolAnnotations.builder()
                        .title("Generate Workbook")
                        .readOnlyHint(false)
                        .destructiveHint(false)
                        .idempotentHint(false)
                        .openWorldHint(false)
                        .build())
                .build();

        return new SyncToolSpecification(tool, (exchange, request) -> {
            try {
                Map<String, Object> args = request.arguments() != null ? request.arguments() : Map.of();

                String fileName = sanitizeFileName(requireString(args, "fileName"));
                int rowCount = requireInt(args, "rowCount");
                if (rowCount < 1 || rowCount > 50_000) {
                    throw new IllegalArgumentException("rowCount must be between 1 and 50000, got: " + rowCount);
                }

                long seed = args.containsKey("seed") && args.get("seed") != null
                        ? parseLong(args.get("seed"), "seed")
                        : new Random().nextLong();

                List<ColumnSpec> columns = parseColumns(args.get("columns"));
                if (columns.isEmpty()) {
                    throw new IllegalArgumentException("columns must contain at least one column specification");
                }

                byte[] bytes = generator.generateSample(columns, rowCount, seed);
                Path destination = resolveSafePath(outputDir, fileName);
                generator.writeToFile(bytes, destination);

                List<String> headers = columns.stream().map(ColumnSpec::header).toList();
                String resourceUri = WorkbookResources.WORKBOOK_URI_PREFIX + fileName;

                Map<String, Object> structured = new LinkedHashMap<>();
                structured.put("fileName", fileName);
                structured.put("filePath", destination.toAbsolutePath().toString());
                structured.put("resourceUri", resourceUri);
                structured.put("rowCount", rowCount);
                structured.put("columnCount", columns.size());
                structured.put("headers", headers);
                structured.put("seed", seed);

                String summary = String.format(
                        "Wrote %s (%d rows, %d columns, seed=%d) to %s",
                        fileName, rowCount, columns.size(), seed, destination.toAbsolutePath()
                );

                return CallToolResult.builder()
                        .addTextContent(summary)
                        .structuredContent(structured)
                        .isError(false)
                        .build();
            } catch (IllegalArgumentException e) {
                return errorResult("Invalid argument: " + e.getMessage());
            } catch (IOException e) {
                return errorResult("Failed to write workbook: " + e.getMessage());
            }
        });
    }

    /**
     * Tool 3: Lists all generated .xlsx workbooks in {@code outputDir}.
     */
    public static SyncToolSpecification listWorkbooksTool(Path outputDir) {
        String inputSchema = """
                {
                  "type": "object",
                  "properties": {}
                }
                """;

        String outputSchema = """
                {
                  "type": "object",
                  "properties": {
                    "directory": { "type": "string" },
                    "count": { "type": "integer" },
                    "workbooks": {
                      "type": "array",
                      "items": {
                        "type": "object",
                        "properties": {
                          "fileName": { "type": "string" },
                          "filePath": { "type": "string" },
                          "resourceUri": { "type": "string" },
                          "sizeBytes": { "type": "integer" },
                          "lastModified": { "type": "string" }
                        },
                        "required": ["fileName", "filePath", "resourceUri", "sizeBytes", "lastModified"]
                      }
                    }
                  },
                  "required": ["directory", "count", "workbooks"]
                }
                """;

        Tool tool = Tool.builder("list_workbooks")
                .title("List Workbooks")
                .description("Lists all generated .xlsx workbooks available in the output directory.")
                .inputSchema(JSON_MAPPER, inputSchema)
                .outputSchema(JSON_MAPPER, outputSchema)
                .annotations(ToolAnnotations.builder()
                        .title("List Workbooks")
                        .readOnlyHint(true)
                        .destructiveHint(false)
                        .idempotentHint(true)
                        .openWorldHint(false)
                        .build())
                .build();

        return new SyncToolSpecification(tool, (exchange, request) -> {
            try {
                List<Map<String, Object>> workbooks = new ArrayList<>();
                if (Files.exists(outputDir)) {
                    try (Stream<Path> paths = Files.list(outputDir)) {
                        List<Path> xlsxFiles = paths
                                .filter(Files::isRegularFile)
                                .filter(p -> p.getFileName().toString().toLowerCase().endsWith(".xlsx"))
                                .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                                .toList();

                        for (Path file : xlsxFiles) {
                            String name = file.getFileName().toString();
                            Map<String, Object> item = new LinkedHashMap<>();
                            item.put("fileName", name);
                            item.put("filePath", file.toAbsolutePath().toString());
                            item.put("resourceUri", WorkbookResources.WORKBOOK_URI_PREFIX + name);
                            item.put("sizeBytes", Files.size(file));
                            item.put("lastModified", Files.getLastModifiedTime(file).toInstant().toString());
                            workbooks.add(item);
                        }
                    }
                }

                Map<String, Object> structured = new LinkedHashMap<>();
                structured.put("directory", outputDir.toAbsolutePath().toString());
                structured.put("count", workbooks.size());
                structured.put("workbooks", workbooks);

                String summary = workbooks.isEmpty()
                        ? "No .xlsx workbooks found in " + outputDir.toAbsolutePath()
                        : "Found " + workbooks.size() + " workbook(s): "
                                + workbooks.stream().map(w -> String.valueOf(w.get("fileName"))).toList();

                return CallToolResult.builder()
                        .addTextContent(summary)
                        .structuredContent(structured)
                        .isError(false)
                        .build();
            } catch (IOException e) {
                return errorResult("Failed to list workbooks: " + e.getMessage());
            }
        });
    }

    /**
     * Tool 4: Deletes a specific generated workbook or clears all generated .xlsx workbooks.
     */
    public static SyncToolSpecification clearWorkbooksTool(Path outputDir) {
        String inputSchema = """
                {
                  "type": "object",
                  "properties": {
                    "fileName": {
                      "type": "string",
                      "description": "Optional specific .xlsx filename to delete. Omit to delete all generated .xlsx workbooks."
                    }
                  }
                }
                """;

        String outputSchema = """
                {
                  "type": "object",
                  "properties": {
                    "deletedCount": { "type": "integer" },
                    "deletedFiles": { "type": "array", "items": { "type": "string" } }
                  },
                  "required": ["deletedCount", "deletedFiles"]
                }
                """;

        Tool tool = Tool.builder("clear_workbooks")
                .title("Clear Workbooks")
                .description("Deletes a specific generated .xlsx workbook or clears all generated .xlsx workbooks.")
                .inputSchema(JSON_MAPPER, inputSchema)
                .outputSchema(JSON_MAPPER, outputSchema)
                .annotations(ToolAnnotations.builder()
                        .title("Clear Workbooks")
                        .readOnlyHint(false)
                        .destructiveHint(true)
                        .idempotentHint(true)
                        .openWorldHint(false)
                        .build())
                .build();

        return new SyncToolSpecification(tool, (exchange, request) -> {
            try {
                Map<String, Object> args = request.arguments() != null ? request.arguments() : Map.of();
                List<String> deletedFiles = new ArrayList<>();

                Object rawFileName = args.get("fileName");
                if (rawFileName != null && !String.valueOf(rawFileName).isBlank()) {
                    String fileName = sanitizeFileName(String.valueOf(rawFileName));
                    Path target = resolveSafePath(outputDir, fileName);
                    if (Files.deleteIfExists(target)) {
                        deletedFiles.add(fileName);
                    }
                } else if (Files.exists(outputDir)) {
                    try (Stream<Path> paths = Files.list(outputDir)) {
                        List<Path> xlsxFiles = paths
                                .filter(Files::isRegularFile)
                                .filter(p -> p.getFileName().toString().toLowerCase().endsWith(".xlsx"))
                                .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                                .toList();
                        for (Path file : xlsxFiles) {
                            Files.deleteIfExists(file);
                            deletedFiles.add(file.getFileName().toString());
                        }
                    }
                }

                Map<String, Object> structured = new LinkedHashMap<>();
                structured.put("deletedCount", deletedFiles.size());
                structured.put("deletedFiles", deletedFiles);

                String summary = deletedFiles.isEmpty()
                        ? "No matching workbooks were deleted."
                        : "Deleted " + deletedFiles.size() + " workbook(s): " + deletedFiles;

                return CallToolResult.builder()
                        .addTextContent(summary)
                        .structuredContent(structured)
                        .isError(false)
                        .build();
            } catch (IllegalArgumentException e) {
                return errorResult("Invalid argument: " + e.getMessage());
            } catch (IOException e) {
                return errorResult("Failed to delete workbooks: " + e.getMessage());
            }
        });
    }

    static List<ColumnSpec> parseColumns(Object rawColumns) {
        if (!(rawColumns instanceof List<?> list)) {
            throw new IllegalArgumentException("columns must be a JSON array");
        }
        List<ColumnSpec> result = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            Object item = list.get(i);
            if (!(item instanceof Map<?, ?> map)) {
                throw new IllegalArgumentException("columns[" + i + "] must be an object");
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> colMap = (Map<String, Object>) map;
            result.add(parseColumnSpec(colMap, i));
        }
        return result;
    }

    private static ColumnSpec parseColumnSpec(Map<String, Object> map, int index) {
        String header = requireString(map, "header");
        String type = requireString(map, "type").toLowerCase();

        ColumnSpec spec = switch (type) {
            case "text" -> {
                Object wordsObj = map.get("words");
                if (wordsObj == null) {
                    yield ColumnSpec.text(header);
                }
                yield ColumnSpec.text(header, parseStringList(wordsObj, "columns[" + index + "].words"));
            }
            case "integer" -> {
                long min = parseLong(map.get("min"), "columns[" + index + "].min");
                long max = parseLong(map.get("max"), "columns[" + index + "].max");
                yield ColumnSpec.integer(header, min, max);
            }
            case "decimal" -> {
                double min = parseDouble(map.get("min"), "columns[" + index + "].min");
                double max = parseDouble(map.get("max"), "columns[" + index + "].max");
                yield ColumnSpec.decimal(header, min, max);
            }
            case "date" -> {
                LocalDate start = parseDate(map.get("start"), "columns[" + index + "].start");
                LocalDate end = parseDate(map.get("end"), "columns[" + index + "].end");
                yield ColumnSpec.date(header, start, end);
            }
            case "choice" -> {
                List<String> options = parseStringList(map.get("options"), "columns[" + index + "].options");
                yield ColumnSpec.choice(header, options);
            }
            default -> throw new IllegalArgumentException(
                    "Unknown column type '" + type + "' at columns[" + index + "]. Expected: text, integer, decimal, date, choice.");
        };

        if (map.containsKey("blankProbability") && map.get("blankProbability") != null) {
            double prob = parseDouble(map.get("blankProbability"), "columns[" + index + "].blankProbability");
            spec = spec.withBlankProbability(prob);
        }
        return spec;
    }

    static String sanitizeFileName(String raw) {
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("fileName must not be blank");
        }
        if (trimmed.contains("/") || trimmed.contains("\\") || trimmed.contains("..")) {
            throw new IllegalArgumentException("fileName must not contain path separators or '..': " + trimmed);
        }
        return trimmed.toLowerCase().endsWith(".xlsx") ? trimmed : trimmed + ".xlsx";
    }

    static Path resolveSafePath(Path outputDir, String fileName) {
        Path normalizedDir = outputDir.toAbsolutePath().normalize();
        Path resolved = normalizedDir.resolve(fileName).normalize();
        if (!resolved.startsWith(normalizedDir)) {
            throw new IllegalArgumentException("Resolved path escapes output directory: " + fileName);
        }
        return resolved;
    }

    private static String requireString(Map<String, Object> map, String key) {
        Object val = map.get(key);
        if (val == null || String.valueOf(val).isBlank()) {
            throw new IllegalArgumentException("Missing required string field: " + key);
        }
        return String.valueOf(val).trim();
    }

    private static int requireInt(Map<String, Object> map, String key) {
        long value = parseLong(map.get(key), key);
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(key + " is out of integer range: " + value);
        }
        return (int) value;
    }

    private static long parseLong(Object val, String field) {
        if (val == null) {
            throw new IllegalArgumentException("Missing required integer field: " + field);
        }
        if (val instanceof Number n) {
            return n.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(val).trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(field + " must be an integer, got: " + val);
        }
    }

    private static double parseDouble(Object val, String field) {
        if (val == null) {
            throw new IllegalArgumentException("Missing required number field: " + field);
        }
        if (val instanceof Number n) {
            return n.doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(val).trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(field + " must be a number, got: " + val);
        }
    }

    private static LocalDate parseDate(Object val, String field) {
        if (val == null || String.valueOf(val).isBlank()) {
            throw new IllegalArgumentException("Missing required ISO-8601 date field: " + field);
        }
        try {
            return LocalDate.parse(String.valueOf(val).trim());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(field + " must be an ISO-8601 date (YYYY-MM-DD), got: " + val);
        }
    }

    private static List<String> parseStringList(Object val, String field) {
        if (!(val instanceof List<?> rawList) || rawList.isEmpty()) {
            throw new IllegalArgumentException(field + " must be a non-empty array of strings");
        }
        List<String> values = new ArrayList<>(rawList.size());
        for (Object item : rawList) {
            if (item == null) {
                throw new IllegalArgumentException(field + " must not contain null items");
            }
            values.add(String.valueOf(item));
        }
        return values;
    }

    private static CallToolResult errorResult(String message) {
        return CallToolResult.builder()
                .addTextContent(message)
                .isError(true)
                .build();
    }
}
