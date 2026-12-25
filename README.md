# MCP_Server_Testing — Custom Java MCP Server & Multi-MCP Quality Engineering Project

End-to-end Model Context Protocol (MCP) testing project combining:
- **Official MCP Server Concepts** (Tools, Resources & Resource Templates, Prompts, and Multi-Server Host Coordination)
- **Test Automation University (TAU):** *Building Custom MCP Servers for Quality Engineering*
- **Reference Repositories:** `pturch/workbook-generator` and `pturch/workbook-viewer-webapp`

---

## Architecture: Multi-MCP Quality Engineering Workflow

MCP servers **never communicate directly with each other** — there is no server-to-server channel in the protocol. Instead, the **AI Host** maintains independent client connections to each server and coordinates the workflow:

```text
                    ┌──────────────────────────────────────────┐
                    │       AI Host (Antigravity / Claude)     │
                    │  [Client 1]    [Client 2]    [Client 3]  │
                    └──────┬─────────────┬─────────────┬───────┘
                           │ stdio       │ stdio       │ stdio
                           ▼             ▼             ▼
                ┌──────────────────┐ ┌───────────┐ ┌────────────────────┐
                │  workbook-tools  │ │ Playwright│ │  Applitools Eyes   │
                │  (Java 21 MCP)   │ │    MCP    │ │        MCP         │
                │  Generate .xlsx  │ │ Drive UI  │ │ Visual Baseline &  │
                │  & CSV Resources │ │ & Upload  │ │ Seeded Diff Check  │
                └────────┬─────────┘ └─────┬─────┘ └─────────┬──────────┘
                         │                 │                 │
                         └──────► .xlsx ───┴──► http://localhost:8080
                                                (workbook-viewer-webapp)
```

---

## Project Structure

```text
MCP_Server_Testing/
├── workbook-mcp-server/        # Custom Java 21 + Maven + MCP Java SDK 2.0.0 server
│   ├── pom.xml
│   └── src/
│       ├── main/java/com/example/workbooktools/
│       │   ├── ColumnSpec.java         # Sealed record hierarchy (text, integer, decimal, date, choice, nullable)
│       │   ├── WorkbookGenerator.java  # Deterministic seeded .xlsx generator (Apache POI)
│       │   ├── WorkbookCsvReader.java  # RFC-4180 .xlsx -> CSV reader for MCP resources
│       │   ├── WorkbookTools.java      # Tools: get_greeting, generate_workbook, list_workbooks, clear_workbooks
│       │   ├── WorkbookResources.java  # Static resources + workbook-tools://workbooks/{fileName} template
│       │   ├── WorkbookPrompts.java    # 5-step guided prompts: design_workbook, review_workbook
│       │   └── WorkbookMcpServer.java  # Stdio MCP server wiring all 3 primitives
│       └── test/java/com/example/workbooktools/
│           ├── WorkbookGeneratorTest.java
│           ├── WorkbookToolsTest.java
│           ├── WorkbookResourcesTest.java
│           ├── WorkbookPromptsTest.java
│           └── WorkbookMcpProtocolIntegrationTest.java  # Real stdio McpClient <-> McpServer test
├── workbook-viewer-webapp/     # Spring Boot + Thymeleaf .xlsx upload & filterable manifest viewer
├── e2e-visual-tests/           # Playwright + TypeScript (+ optional Applitools Eyes) E2E suite
├── mcp.config.example.json     # Multi-MCP config (workbook-tools + playwright + applitools-mcp)
└── README.md
```

---

## Core MCP Primitives Implemented

| Primitive | Who Controls It | Implemented in `workbook-mcp-server` |
| :--- | :--- | :--- |
| **Tools** | **Model** (autonomous action) | `get_greeting`, `generate_workbook`, `list_workbooks`, `clear_workbooks` (with JSON `inputSchema`, `outputSchema`, `structuredContent`, and `isError: true` validation) |
| **Resources** | **Application / Host** (read-only context) | `workbook-tools://schema/column-spec`, `workbook-tools://info/server-capabilities`, and Resource Template `workbook-tools://workbooks/{fileName}` (CSV + `RESOURCE_NOT_FOUND` on missing files) |
| **Prompts** | **User** (explicit reusable template) | `design_workbook` (5-step schema-first generator guide), `review_workbook` (5-step MCP-only audit with anti-thrashing guardrail — no Python/Node/bash) |

> **Why `.prompts(false)` and `.resources(false, false)`?**
> Calling `.prompts(...)` enables the capability; the boolean is `listChanged` (whether the server dynamically adds/removes items at runtime and emits `list_changed` notifications). Static resources/prompts use `false`; tools advertise `true`.

---

## Prerequisites

- **Java 21+** and **Maven 3.9+** (`java -version`, `mvn -version`)
- **Node.js 20+** and **npm** (`node -v`, `npm -v`)
- **Git Bash** or **PowerShell** (Windows), or standard Bash/Zsh (macOS/Linux)

---

## Quick Start

> **Note:** There is no `pom.xml` in the repository root (`MCP_Server_Testing/`). Always `cd` into the target module (`workbook-mcp-server` or `workbook-viewer-webapp`) or pass `-f <module>/pom.xml` when running Maven from the root directory.

### 1. Build & Run All Java Tests (MCP Server + Protocol Integration Test)

Runs all 15 unit and stdio JSON-RPC integration tests (`WorkbookGeneratorTest`, `WorkbookToolsTest`, `WorkbookResourcesTest`, `WorkbookPromptsTest`, `WorkbookMcpProtocolIntegrationTest`):

```bash
cd workbook-mcp-server
mvn test
```

*(Or from the repo root: `mvn -f workbook-mcp-server/pom.xml test`)*

### 2. Inspect with MCP Inspector (Zero LLM Tokens)

```bash
cd workbook-mcp-server
mvn compile
# Windows (Git Bash / PowerShell)
npx @modelcontextprotocol/inspector mvn.cmd -q exec:java
# macOS / Linux
npx @modelcontextprotocol/inspector mvn -q exec:java
```

Open the printed `localhost` URL → click **Connect**, then verify:
- **Tools tab (Positive):** Run `get_greeting`, `generate_workbook` (with `seed: 42`), and `list_workbooks` — inspect both text content and `structuredContent`.
- **Tools tab (Negative):** Run `generate_workbook` with `rowCount: 0`, inverted `min: 20, max: 10`, or `"type": "unknown"` — verify `isError: true` with `"Invalid argument: ..."` while the server stays alive.
- **Resources tab (Positive):** Read `workbook-tools://schema/column-spec`, and under **Resource Templates** read `workbook-tools://workbooks/<your-file>.xlsx` as CSV.
- **Resources tab (Negative):** Read `workbook-tools://workbooks/missing.xlsx` — verify `RESOURCE_NOT_FOUND` (`-32002`).
- **Prompts tab (Positive & Negative):** Test `design_workbook` (with and without `rowCount`) and `review_workbook` (with and without `fileName`) — confirm `(not provided)` is injected cleanly instead of `null`.

### 3. Start the Workbook Viewer Web App

In **Terminal 1**:

```bash
cd workbook-viewer-webapp
mvn spring-boot:run
```

*(Or from the repo root: `mvn -f workbook-viewer-webapp/pom.xml spring-boot:run`)*

Verify the upload page loads at `http://localhost:8080`.

### 4. Run the Playwright (+ Optional Applitools Eyes) E2E Visual Tests

With `workbook-viewer-webapp` running on `http://localhost:8080`, open **Terminal 2**:

```bash
cd e2e-visual-tests
npm install
npx playwright install chromium

# Type-check & run headless E2E (MCP -> WebApp -> Run 1 vs Run 2 deterministic check)
npm run typecheck
npm test

# Watch the browser execute live
npm run test:headed

# View the HTML test report
npm run test:report
```

#### Optional: Enable Applitools Eyes Visual Checkpoints

Keep your API key in environment variables only (never commit it to Git):

```bash
# Git Bash / macOS / Linux
APPLITOOLS_API_KEY="<YOUR_EXECUTE_KEY>" npm test
```

```powershell
# PowerShell
$env:APPLITOOLS_API_KEY = "<YOUR_EXECUTE_KEY>"
npm test
```

> **Windows / OneDrive Tip:** If OneDrive briefly locks `e2e-visual-tests/test-results` with `EPERM: operation not permitted, rmdir`, redirect Playwright's output directory to your temp folder:
> ```bash
> npx playwright test --output="${TEMP}/pw-results"
> ```

### 5. Connect All 3 Servers in Your AI Host

Copy `mcp.config.example.json` into your host's **global (machine-local)** MCP config (e.g., Antigravity `~/.gemini/config/mcp_config.json` or Claude `mcp.json`), replace the repo path and `<YOUR_APPLITOOLS_EXECUTE_API_KEY>`, and reload MCP servers.

For maximum reliability regardless of the host's working directory, pass `-f` and `WORKBOOK_OUTPUT_DIR` for `workbook-tools`:

```json
"workbook-tools": {
  "type": "stdio",
  "command": "mvn.cmd",
  "args": [
    "-q",
    "-f",
    "<PATH_TO_REPO>/workbook-mcp-server/pom.xml",
    "exec:java"
  ],
  "cwd": "<PATH_TO_REPO>/workbook-mcp-server",
  "env": {
    "WORKBOOK_OUTPUT_DIR": "<PATH_TO_REPO>/workbook-mcp-server/generated-workbooks"
  },
  "disabled": false
}
```

> **Note:** On macOS/Linux, use `"mvn"` and `"npx"` instead of `"mvn.cmd"` and `"npx.cmd"`. Ensure `"exec:java"` has no space around the colon.

Then, with `workbook-viewer-webapp` running on `http://localhost:8080`, run the multi-MCP E2E workflow prompt in your AI host:
> Use `workbook-tools` (`generate_workbook`) with `seed: 42` to create a sample spreadsheet, open `http://localhost:8080` with Playwright, upload and view it, capture a visual baseline with Applitools Eyes, then regenerate with the same seed and verify Run 2 matches identically.

*(In this architecture, `workbook-tools` generates/reads workbooks via MCP, Playwright MCP drives the live browser, `applitools-mcp` verifies keys and inspects/reviews Eyes batches, and `@applitools/eyes-playwright` in `e2e-visual-tests` captures and compares Applitools Eyes visual checkpoints.)*

---

## When to Use MCP vs. Skip MCP

- **Use MCP when:** the model needs live data (databases, local files, running services), needs to perform real actions, or you want one reusable server shared across multiple AI tools (solving the $N \times M$ integration problem).
- **Skip MCP when:** a direct CLI command, library call, or simple REST API already does the job for a single local consumer.
#   M C P _ S e r v e r _ T e s t i n g  
 