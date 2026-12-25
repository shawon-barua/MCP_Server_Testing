import { spawn, type ChildProcessWithoutNullStreams } from 'node:child_process';
import * as path from 'node:path';
import * as readline from 'node:readline';

interface JsonRpcResponse {
  jsonrpc: '2.0';
  id?: number;
  result?: Record<string, unknown>;
  error?: { code: number; message: string; data?: unknown };
}

/**
 * Lightweight JSON-RPC stdio MCP client used by Playwright tests to invoke
 * the Java workbook-mcp-server directly (generate_workbook, list_workbooks, etc.)
 * so E2E tests validate the exact MCP -> WebApp -> Visual pipeline.
 */
export class WorkbookMcpClient {
  private proc: ChildProcessWithoutNullStreams | null = null;
  private nextId = 1;
  private readonly pending = new Map<
    number,
    { resolve: (res: JsonRpcResponse) => void; reject: (err: Error) => void }
  >();

  constructor(private readonly serverDir: string) {}

  async start(): Promise<void> {
    const command = process.platform === 'win32' ? 'mvn.cmd' : 'mvn';
    this.proc = spawn(command, ['-q', 'exec:java'], {
      cwd: this.serverDir,
      stdio: ['pipe', 'pipe', 'pipe'],
      shell: process.platform === 'win32',
    });

    const rl = readline.createInterface({ input: this.proc.stdout });
    rl.on('line', (line) => {
      const trimmed = line.trim();
      if (!trimmed.startsWith('{')) return;
      try {
        const msg = JSON.parse(trimmed) as JsonRpcResponse;
        if (typeof msg.id === 'number' && this.pending.has(msg.id)) {
          const waiter = this.pending.get(msg.id)!;
          this.pending.delete(msg.id);
          waiter.resolve(msg);
        }
      } catch {
        // Ignore non-JSON lines if Maven prints anything before startup
      }
    });

    this.proc.on('exit', (code) => {
      for (const [, waiter] of this.pending) {
        waiter.reject(new Error(`MCP server exited unexpectedly with code ${code}`));
      }
      this.pending.clear();
    });

    // Standard MCP initialize handshake
    await this.request('initialize', {
      protocolVersion: '2025-03-26',
      capabilities: {},
      clientInfo: { name: 'playwright-e2e-client', version: '1.0.0' },
    });
    this.notify('notifications/initialized', {});
  }

  async callTool(name: string, args: Record<string, unknown>): Promise<Record<string, unknown>> {
    const response = await this.request('tools/call', { name, arguments: args });
    if (response.error) {
      throw new Error(`MCP tool '${name}' failed: ${response.error.message}`);
    }
    return response.result ?? {};
  }

  async stop(): Promise<void> {
    if (!this.proc) return;
    this.proc.stdin.end();
    this.proc.kill();
    this.proc = null;
  }

  private request(method: string, params: Record<string, unknown>): Promise<JsonRpcResponse> {
    if (!this.proc) {
      return Promise.reject(new Error('MCP server is not started'));
    }
    const id = this.nextId++;
    const payload = JSON.stringify({ jsonrpc: '2.0', id, method, params });

    return new Promise((resolve, reject) => {
      this.pending.set(id, { resolve, reject });
      this.proc!.stdin.write(payload + '\n');
    });
  }

  private notify(method: string, params: Record<string, unknown>): void {
    if (!this.proc) return;
    const payload = JSON.stringify({ jsonrpc: '2.0', method, params });
    this.proc.stdin.write(payload + '\n');
  }
}

export function defaultServerDir(): string {
  return path.resolve(__dirname, '..', '..', 'workbook-mcp-server');
}
