import { expect, type Locator, type Page } from '@playwright/test';

/**
 * Page Object Model for the Spring Boot Manifest Viewer web application
 * (workbook-viewer-webapp).
 */
export class ManifestViewerPage {
  readonly page: Page;
  readonly heading: Locator;
  readonly fileInput: Locator;
  readonly uploadButton: Locator;
  readonly errorBanner: Locator;
  readonly table: Locator;
  readonly headerCells: Locator;
  readonly dataRows: Locator;
  readonly visibleRows: Locator;
  readonly rowCountLabel: Locator;
  readonly clearFiltersButton: Locator;
  readonly backLink: Locator;

  constructor(page: Page) {
    this.page = page;
    this.heading = page.getByRole('heading', { level: 1 });
    this.fileInput = page.locator('input#file[type="file"]');
    this.uploadButton = page.getByRole('button', { name: /upload & view/i });
    this.errorBanner = page.locator('.error');
    this.table = page.locator('#manifest-table');
    this.headerCells = page.locator('#manifest-table thead tr.headers th');
    this.dataRows = page.locator('#manifest-table tbody tr:not(.empty)');
    this.visibleRows = page.locator('#manifest-table tbody tr:not(.empty):not(.hidden)');
    this.rowCountLabel = page.locator('#row-count');
    this.clearFiltersButton = page.getByRole('button', { name: /clear filters/i });
    this.backLink = page.getByRole('link', { name: /upload another file/i });
  }

  async goto(): Promise<void> {
    await this.page.goto('/');
    await expect(this.heading).toHaveText('Manifest Viewer');
  }

  async uploadWorkbook(filePath: string): Promise<void> {
    await this.fileInput.setInputFiles(filePath);
    await this.uploadButton.click();
    await expect(this.table).toBeVisible();
  }

  async getHeaders(): Promise<string[]> {
    return (await this.headerCells.allTextContents()).map((h) => h.trim());
  }

  async getVisibleTableMatrix(): Promise<string[][]> {
    const rowCount = await this.visibleRows.count();
    const matrix: string[][] = [];
    for (let i = 0; i < rowCount; i++) {
      const cells = await this.visibleRows.nth(i).locator('td').allTextContents();
      matrix.push(cells.map((c) => c.trim()));
    }
    return matrix;
  }

  async filterColumn(headerName: string, query: string): Promise<void> {
    const input = this.page.getByPlaceholder(`Filter ${headerName}`);
    await input.fill(query);
  }
}
