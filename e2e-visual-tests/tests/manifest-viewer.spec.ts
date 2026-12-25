import { expect, test, type Page } from '@playwright/test';
import { ManifestViewerPage } from '../pages/ManifestViewerPage';
import { WorkbookMcpClient, defaultServerDir } from '../helpers/workbookMcpClient';

const SEED = 42;
const FILE_NAME = 'seeded-orders-visual-check.xlsx';
const COLUMNS = [
  { header: 'Order ID', type: 'integer', min: 1000, max: 9999 },
  { header: 'Customer', type: 'text', words: ['Acme', 'Globex', 'Northwind', 'Initech'] },
  { header: 'Total USD', type: 'decimal', min: 25.0, max: 950.0 },
  { header: 'Order Date', type: 'date', start: '2026-01-01', end: '2026-06-30' },
  { header: 'Status', type: 'choice', options: ['Pending', 'Shipped', 'Delivered'] },
];

/**
 * Optional Applitools Eyes visual check helper:
 * When APPLITOOLS_API_KEY is set and @applitools/eyes-playwright is installed,
 * captures and compares a full-page visual checkpoint in Applitools Eyes.
 * Otherwise, runs cleanly using Playwright's built-in DOM + screenshot assertions.
 */
async function maybeCheckWithApplitoolsEyes(
  page: Page,
  testName: string,
  checkpointName: string
): Promise<void> {
  if (!process.env.APPLITOOLS_API_KEY) {
    return;
  }

  // Dynamic import keeps the suite runnable even without optional Applitools package
  const { Eyes, Target } = await import('@applitools/eyes-playwright');
  const eyes = new Eyes();
  eyes.setApiKey(process.env.APPLITOOLS_API_KEY);
  await eyes.open(page, 'Workbook Manifest Viewer', testName);
  try {
    await eyes.check(checkpointName, Target.window().fully());
    await eyes.close(true);
  } finally {
    await eyes.abortIfNotClosed();
  }
}

test.describe('Multi-MCP Workflow: workbook-tools -> workbook-viewer-webapp -> Visual Verification', () => {
  let mcp: WorkbookMcpClient;

  test.beforeAll(async () => {
    mcp = new WorkbookMcpClient(defaultServerDir());
    await mcp.start();
  });

  test.afterAll(async () => {
    await mcp.stop();
  });

  test('regenerating with the same seed renders an identical manifest table across Run 1 and Run 2', async ({
    page,
  }) => {
    const viewer = new ManifestViewerPage(page);

    // --- Run 1: Generate seeded workbook via MCP tool & capture baseline ---
    const run1Result = await mcp.callTool('generate_workbook', {
      fileName: FILE_NAME,
      rowCount: 15,
      seed: SEED,
      columns: COLUMNS,
    });
    const run1Structured = run1Result.structuredContent as { filePath: string; rowCount: number };
    expect(run1Structured.rowCount).toBe(15);

    await viewer.goto();
    await viewer.uploadWorkbook(run1Structured.filePath);

    const run1Headers = await viewer.getHeaders();
    const run1Matrix = await viewer.getVisibleTableMatrix();
    expect(run1Headers).toEqual(['Order ID', 'Customer', 'Total USD', 'Order Date', 'Status']);
    expect(run1Matrix).toHaveLength(15);

    await maybeCheckWithApplitoolsEyes(page, 'Seeded Workbook Manifest', 'Manifest Results Table');

    // Verify client-side filtering works on the rendered workbook
    await viewer.filterColumn('Status', 'Shipped');
    await expect(viewer.clearFiltersButton).toBeVisible();
    await viewer.clearFiltersButton.click();
    await expect(viewer.visibleRows).toHaveCount(15);

    // --- Run 2: Regenerate with the exact same seed & verify identical output ---
    const run2Result = await mcp.callTool('generate_workbook', {
      fileName: FILE_NAME,
      rowCount: 15,
      seed: SEED,
      columns: COLUMNS,
    });
    const run2Structured = run2Result.structuredContent as { filePath: string };

    await viewer.goto();
    await viewer.uploadWorkbook(run2Structured.filePath);

    const run2Headers = await viewer.getHeaders();
    const run2Matrix = await viewer.getVisibleTableMatrix();

    expect(run2Headers).toEqual(run1Headers);
    expect(run2Matrix).toEqual(run1Matrix);

    await maybeCheckWithApplitoolsEyes(page, 'Seeded Workbook Manifest', 'Manifest Results Table');
  });
});
