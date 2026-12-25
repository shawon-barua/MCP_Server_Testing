package com.example.workbooktools;

import io.modelcontextprotocol.server.McpServerFeatures.SyncPromptSpecification;
import io.modelcontextprotocol.spec.McpSchema.GetPromptResult;
import io.modelcontextprotocol.spec.McpSchema.Prompt;
import io.modelcontextprotocol.spec.McpSchema.PromptArgument;
import io.modelcontextprotocol.spec.McpSchema.PromptMessage;
import io.modelcontextprotocol.spec.McpSchema.Role;
import io.modelcontextprotocol.spec.McpSchema.TextContent;

import java.util.List;
import java.util.Map;

/**
 * MCP Prompts (User-Controlled Reusable Templates) exposed by workbook-tools:
 * <ul>
 *   <li>{@code design_workbook} — 5-step guided workflow for designing and generating a sample workbook</li>
 *   <li>{@code review_workbook} — 5-step guided quality audit that uses only MCP tools/resources (preventing shell/Python thrashing)</li>
 * </ul>
 */
public final class WorkbookPrompts {

    private WorkbookPrompts() {
    }

    public static SyncPromptSpecification designWorkbookPrompt() {
        Prompt prompt = Prompt.builder("design_workbook")
                .title("design workbook")
                .description("makes a workbook")
                .arguments(List.of(
                        PromptArgument.builder("description")
                                .description("What kind of workbook to create.")
                                .required(false)
                                .build(),
                        PromptArgument.builder("rowCount")
                                .description("Target number of rows to generate.")
                                .required(false)
                                .build()
                ))
                .build();

        return new SyncPromptSpecification(prompt, (exchange, request) -> {
            Map<String, Object> args = request.arguments() != null ? request.arguments() : Map.of();
            String description = argOrDefault(args, "description", "(not provided)");
            String rowCount = argOrDefault(args, "rowCount", "(not provided)");

            String text = """
                    Design a sample Excel workbook for: %s
                    Target row count: %s

                    Follow these steps in order:
                    1. Confirm that you have both a workbook description and a target row count. If either is not provided, ask the user for it and wait for their answer before continuing.
                    2. Read the available resources (such as workbook-tools://schema/column-spec) before choosing the columns.
                    3. Choose a file name and a set of columns that reflect the description.
                    4. Call generate_workbook.
                    5. Call list_workbooks to confirm that the file was created.
                    """.formatted(description, rowCount);

            return GetPromptResult.builder(List.of(
                            PromptMessage.builder(Role.USER, TextContent.builder(text).build()).build()
                    ))
                    .description("Guides designing and generating a sample workbook step by step.")
                    .build();
        });
    }

    public static SyncPromptSpecification reviewWorkbookPrompt() {
        Prompt prompt = Prompt.builder("review_workbook")
                .title("review workbook")
                .description("review a previously generated workbook's data for quality and consistency with its column specs")
                .arguments(List.of(
                        PromptArgument.builder("fileName")
                                .description("The name of the generated workbook file (ending in .xlsx).")
                                .required(false)
                                .build()
                ))
                .build();

        return new SyncPromptSpecification(prompt, (exchange, request) -> {
            Map<String, Object> args = request.arguments() != null ? request.arguments() : Map.of();
            String fileName = argOrDefault(args, "fileName", "(not provided)");

            String text = """
                    Review the generated workbook %s for data quality.

                    Follow these steps in order:
                    1. Confirm that the file name above is a real value and ends in .xlsx. If it isn't, ask the user for a file name and wait for their answer before continuing.
                    2. Call list_workbooks to confirm the file exists. If it doesn't exist, let the user know.
                    3. Read the resource workbook-tools://workbooks/%s to get its contents as a CSV.
                    4. Check the data for internal consistency and make sure there are no issues across it.
                    5. Report a verdict of PASS or FAIL.

                    Use only the tools and resources provided by this MCP server to perform this review. Do not inspect the file with shell commands or the file system (no Python, no Node, no bash).
                    """.formatted(fileName, fileName);

            return GetPromptResult.builder(List.of(
                            PromptMessage.builder(Role.USER, TextContent.builder(text).build()).build()
                    ))
                    .description("Reviews a generated workbook for data quality using only MCP tools and resources.")
                    .build();
        });
    }

    private static String argOrDefault(Map<String, Object> args, String key, String fallback) {
        Object value = args.get(key);
        if (value == null) {
            return fallback;
        }
        String str = String.valueOf(value).trim();
        return str.isEmpty() ? fallback : str;
    }
}
