# MCP_Server_Testing

> **Custom Java 21 MCP Server & Multi-MCP Quality Engineering Reference Project**

[![Java](https://img.shields.io/badge/Java-21-ED8B00?logo=openjdk&logoColor=white)](https://openjdk.org/)
[![Maven](https://img.shields.io/badge/Maven-3.9+-C71A36?logo=apachemaven&logoColor=white)](https://maven.apache.org/)
[![MCP Java SDK](https://img.shields.io/badge/MCP_Java_SDK-2.0.0-4A90E2)](https://modelcontextprotocol.io/)
[![Spring Boot](https://img.shields.io/badge/Spring_Boot-Web_App-6DB33F?logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![Playwright](https://img.shields.io/badge/Playwright-TypeScript-2EAD33?logo=playwright&logoColor=white)](https://playwright.dev/)
[![Applitools Eyes](https://img.shields.io/badge/Applitools-Eyes_Visual_AI-00C4B3)](https://applitools.com/)
[![M8ven Score](https://m8ven.ai/badge/mcp/shawon-barua-mcp-server-testing-mwh8n4?v=8c075bc86f7081737f378f11531e0c83)](https://m8ven.ai/mcp/shawon-barua-mcp-server-testing-mwh8n4?s=readme)

An end-to-end **Model Context Protocol (MCP)** quality engineering project demonstrating all three MCP primitives (**Tools**, **Resources & Resource Templates**, and **Prompts**) alongside multi-server host orchestration across **workbook-tools**, **Playwright**, and **Applitools Eyes**.

Inspired by:
- **Official MCP Architecture** (Tools, Resources, Prompts, and Multi-Server Host Coordination)
- **Test Automation University (TAU):** *Building Custom MCP Servers for Quality Engineering*
- **Reference Repositories:** `pturch/workbook-generator` and `pturch/workbook-viewer-webapp`

---

## Table of Contents

- [Architecture](#architecture)
- [Project Structure](#project-structure)
- [Core MCP Primitives](#core-mcp-primitives)
- [Prerequisites](#prerequisites)
- [Quick Start](#quick-start)
  - [1. Build & Test the Java MCP Server](#1-build--test-the-java-mcp-server)
  - [2. Inspect with MCP Inspector](#2-inspect-with-mcp-inspector)
  - [3. Start the Workbook Viewer Web App](#3-start-the-workbook-viewer-web-app)
  - [4. Run Playwright & Applitools Eyes E2E Tests](#4-run-playwright--applitools-eyes-e2e-tests)
  - [5. Connect All 3 Servers in Your AI Host](#5-connect-all-3-servers-in-your-ai-host)
- [When to Use MCP vs. Skip MCP](#when-to-use-mcp-vs-skip-mcp)

---

## Architecture

MCP servers **never communicate directly with each other** — there is no server-to-server channel in the protocol. Instead, the **AI Host** maintains independent stdio client connections to each server and orchestrates the end-to-end workflow:

```mermaid
flowchart TB
    Host["AI Host (Antigravity / Claude)<br/>Client 1 · Client 2 · Client 3"]

    Host -- "stdio" --> W["workbook-tools<br/>(Java 21 MCP Server)<br/>Generate .xlsx & CSV Resources"]
    Host -- "stdio" --> P["Playwright MCP<br/>Drive Browser UI & Upload"]
    Host -- "stdio" --> A["Applitools Eyes MCP<br/>Visual Baseline & Diff Review"]

    W -- "writes seeded .xlsx" --> File[("generated-workbooks/*.xlsx")]
    File -- "uploads file" --> P
    P -- "http://localhost:8080" --> App["workbook-viewer-webapp<br/>(Spring Boot + Thymeleaf)"]
    App -. "visual checkpoints<br/>(@applitools/eyes-playwright)" .-> A
```

---

## Project Structure

```text
MCP_Server_Testing/
├── workbook-mcp-server/                 # Custom Java 21 + Maven + MCP Java SDK 2.0.0 server
│   ├── pom.xml
│   └── src/
│       ├── main/java/com/example/workbooktools/
│       │   ├── ColumnSpec.java          # Sealed record hierarchy (text, integer, decimal, date, choice, nullable)
│       │   ├── WorkbookGenerator.java   # Deterministic seeded .xlsx generator (Apache POI)
│       │   ├── WorkbookCsvReader.java   # RFC-4180 .xlsx -> CSV reader for MCP resources
│       │   ├── WorkbookTools.java       # Tools: get_greeting, generate_workbook, list_workbooks, clear_workbooks
│       │   ├── WorkbookResources.java   # Static resources + workbook-tools://workbooks/{fileName} template
│       │   ├── WorkbookPrompts.java     # 5-step guided prompts: design_workbook, review_workbook
│       │   └── WorkbookMcpServer.java   # Stdio MCP server wiring all 3 primitives
│       └── test/java/com/example/workbooktools/
│           ├── WorkbookGeneratorTest.java
│           ├── WorkbookToolsTest.java
│           ├── WorkbookResourcesTest.java
│           ├── WorkbookPromptsTest.java
│           └── WorkbookMcpProtocolIntegrationTest.java   # Real stdio McpClient <-> McpServer test
├── workbook-viewer-webapp/              # Spring Boot + Thymeleaf .xlsx upload & filterable manifest viewer
│   └── pom.xml
├── e2e-visual-tests/                    # Playwright + TypeScript (+ optional Applitools Eyes) E2E suite
│   ├── helpers/workbookMcpClient.ts     # Lightweight stdio JSON-RPC MCP client
│   ├── pages/ManifestViewerPage.ts      # Page Object Model for the viewer UI
│   ├── tests/manifest-viewer.spec.ts    # Seeded Run 1 vs. Run 2 E2E & visual regression test
│   ├── package.json
│   └── playwright.config.ts
├── mcp.config.example.json              # Multi-MCP config template (workbook-tools + playwright + applitools-mcp)
├── .gitignore
└── README.md
```

---

## Core MCP Primitives

| Primitive | Controlled By | Implemented in `workbook-mcp-server` |
| :--- | :--- | :--- |
| **Tools** | **Model** (autonomous action) | `get_greeting`, `generate_workbook`, `list_workbooks`, `clear_workbooks` (typed `inputSchema`, `outputSchema`, `structuredContent`, and `isError: true` validation) |
| **Resources** | **Application / Host** (read-only context) | `workbook-tools://schema/column-spec`, `workbook-tools://info/server-capabilities`, and template `workbook-tools://workbooks/{fileName}` (CSV + `RESOURCE_NOT_FOUND` on missing files) |
| **Prompts** | **User** (explicit reusable template) | `design_workbook` (5-step schema-first generator guide) and `review_workbook` (5-step MCP-only audit with anti-thrashing guardrail) |

> [!NOTE]
> **Why `.prompts(false)` and `.resources(false, false)`?**
> Calling `.prompts(...)` enables the capability; the boolean controls `listChanged` (whether the server dynamically adds/removes items at runtime and emits `list_changed` notifications). Static resources and prompts use `false`, while tools advertise `true`.

---

## Prerequisites

- **Java 21+** and **Maven 3.9+** (`java -version`, `mvn -version`)
- **Node.js 20+** and **npm** (`node -v`, `npm -v`)
- **Git Bash** or **PowerShell** on Windows, or standard Bash/Zsh on macOS/Linux

---

## Quick Start

> [!IMPORTANT]
> There is **no `pom.xml` in the repository root** (`MCP_Server_Testing/`). Always `cd` into the target Maven module (`workbook-mcp-server` or `workbook-viewer-webapp`) or pass `-f <module>/pom.xml` when running Maven from the root folder.

### 1. Build & Test the Java MCP Server

Runs all **15 unit and stdio JSON-RPC protocol integration tests**:

```bash
cd workbook-mcp-server
mvn test
```

Or run directly from the repo root:

```bash
mvn -f workbook-mcp-server/pom.xml test
```

---

### 2. Inspect with MCP Inspector

Test every tool, resource, and prompt interactively with **zero LLM tokens**:

```bash
cd workbook-mcp-server
mvn compile

# Windows (Git Bash / PowerShell)
npx @modelcontextprotocol/inspector mvn.cmd -q exec:java

# macOS / Linux
npx @modelcontextprotocol/inspector mvn -q exec:java
```

Open the printed `localhost` URL and click **Connect**, then verify:

| Tab | Positive Check | Negative Check |
| :--- | :--- | :--- |
| **Tools** | Run `get_greeting`, `generate_workbook` (`seed: 42`), and `list_workbooks`; inspect text + `structuredContent`. | Run `generate_workbook` with `rowCount: 0`, inverted `min: 20, max: 10`, or `"type": "unknown"`; verify `isError: true` with `"Invalid argument: ..."` while the server stays alive. |
| **Resources** | Read `workbook-tools://schema/column-spec` and template `workbook-tools://workbooks/<file>.xlsx` as CSV. | Read `workbook-tools://workbooks/missing.xlsx`; verify `RESOURCE_NOT_FOUND` (`-32002`). |
| **Prompts** | Test `design_workbook` (with and without `rowCount`) and `review_workbook` (with and without `fileName`). | Confirm `(not provided)` is injected cleanly instead of `null`. |

---

### 3. Start the Workbook Viewer Web App

In **Terminal 1**:

```bash
cd workbook-viewer-webapp
mvn spring-boot:run
```

Or from the repo root:

```bash
mvn -f workbook-viewer-webapp/pom.xml spring-boot:run
```

Verify the upload page loads at `http://localhost:8080`.

---

### 4. Run Playwright & Applitools Eyes E2E Tests

With `workbook-viewer-webapp` running on `http://localhost:8080`, open **Terminal 2**:

```bash
cd e2e-visual-tests
npm install
npx playwright install chromium

# Type-check & run headless E2E (MCP -> WebApp -> deterministic Run 1 vs. Run 2 verification)
npm run typecheck
npm test

# Watch the browser execute live
npm run test:headed

# Open the Playwright HTML report
npm run test:report
```

#### Optional: Enable Applitools Eyes Visual Checkpoints

Keep your API key in environment variables only (never commit secrets to Git):

**Git Bash / macOS / Linux:**

```bash
APPLITOOLS_API_KEY="<YOUR_EXECUTE_KEY>" npm test
```

**PowerShell:**

```powershell
$env:APPLITOOLS_API_KEY = "<YOUR_EXECUTE_KEY>"
npm test
```

> [!TIP]
> **Windows / OneDrive:** If OneDrive briefly locks `e2e-visual-tests/test-results` (`EPERM: operation not permitted, rmdir`), redirect Playwright's output folder to your system temp directory:
> `npx playwright test --output="${TEMP}/pw-results"`

---

### 5. Connect All 3 Servers in Your AI Host

Copy [`mcp.config.example.json`](./mcp.config.example.json) into your host's **global (machine-local)** MCP config (for example, Antigravity `~/.gemini/config/mcp_config.json` or Claude `mcp.json`), replace the repo path and `<YOUR_APPLITOOLS_EXECUTE_API_KEY>`, and reload MCP servers.

For reliability regardless of the host's working directory, pass `-f` and `WORKBOOK_OUTPUT_DIR` for `workbook-tools`:

```json
{
  "mcpServers": {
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
  }
}
```

> [!NOTE]
> On macOS/Linux, use `"mvn"` and `"npx"` instead of `"mvn.cmd"` and `"npx.cmd"`. Make sure `"exec:java"` has no space around the colon.

With `workbook-viewer-webapp` running on `http://localhost:8080`, run this multi-MCP workflow prompt in your AI host:

> Use `workbook-tools` (`generate_workbook`) with `seed: 42` to create a sample spreadsheet, open `http://localhost:8080` with Playwright, upload and view it, capture a visual baseline with Applitools Eyes, then regenerate with the same seed and verify Run 2 matches identically.

**How the pieces work together:**
- **`workbook-tools` MCP** generates seeded `.xlsx` files and serves RFC-4180 CSV resources.
- **Playwright MCP** drives the live browser UI to upload files and verify rendered tables.
- **`applitools-mcp`** validates API keys, configures checkpoints, and inspects/reviews Eyes batches.
- **`@applitools/eyes-playwright`** (in `e2e-visual-tests`) captures and compares full-page visual baselines in Applitools Eyes.

---

## When to Use MCP vs. Skip MCP

- **Use MCP when:** the model needs live data (databases, local files, running services), needs to perform real actions, or you want one reusable server shared across multiple AI tools (solving the **N × M** integration problem).
- **Skip MCP when:** a direct CLI command, library call, or simple REST API already does the job for a single local consumer.
