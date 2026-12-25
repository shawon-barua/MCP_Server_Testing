package com.example.workbooktools;

import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Reads an .xlsx workbook's first sheet into RFC-4180 CSV text so MCP resource
 * handlers can expose workbook contents directly to clients without shell scripts.
 */
public final class WorkbookCsvReader {

    private WorkbookCsvReader() {
    }

    public static String toCsv(Path xlsxPath) throws IOException {
        try (InputStream in = Files.newInputStream(xlsxPath);
             XSSFWorkbook workbook = new XSSFWorkbook(in)) {
            if (workbook.getNumberOfSheets() == 0) {
                return "";
            }
            Sheet sheet = workbook.getSheetAt(0);
            DataFormatter formatter = new DataFormatter();
            StringBuilder csv = new StringBuilder();

            int firstRowNum = sheet.getFirstRowNum();
            int lastRowNum = sheet.getLastRowNum();
            int columnCount = 0;

            Row headerRow = sheet.getRow(firstRowNum);
            if (headerRow != null && headerRow.getLastCellNum() > 0) {
                columnCount = headerRow.getLastCellNum();
            }

            for (int r = firstRowNum; r <= lastRowNum; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                int cols = Math.max(columnCount, Math.max(0, (int) row.getLastCellNum()));
                if (r > firstRowNum) {
                    csv.append('\n');
                }
                for (int c = 0; c < cols; c++) {
                    if (c > 0) {
                        csv.append(',');
                    }
                    String value = formatter.formatCellValue(row.getCell(c));
                    csv.append(escapeCsv(value));
                }
            }
            return csv.toString();
        }
    }

    static String escapeCsv(String value) {
        if (value == null) {
            return "";
        }
        boolean needsQuotes = value.indexOf(',') >= 0
                || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0
                || value.indexOf('\r') >= 0;
        if (!needsQuotes) {
            return value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
