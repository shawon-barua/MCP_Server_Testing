package com.example.workbooktools;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WorkbookGeneratorTest {

    private final WorkbookGenerator generator = new WorkbookGenerator();

    @Test
    void generateSampleWithSameSeedProducesIdenticalData() throws IOException {
        List<ColumnSpec> specs = List.of(
                ColumnSpec.integer("Order ID", 1000, 9999),
                ColumnSpec.text("Customer", List.of("Acme", "Globex", "Northwind")),
                ColumnSpec.decimal("Total", 10.0, 500.0),
                ColumnSpec.date("Order Date", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)),
                ColumnSpec.choice("Status", List.of("Pending", "Shipped", "Delivered"))
        );

        byte[] run1 = generator.generateSample(specs, 25, 42L);
        byte[] run2 = generator.generateSample(specs, 25, 42L);

        assertEquals(readRows(run1), readRows(run2), "Seeded generation must be 100% deterministic");
        assertEquals(26, readRows(run1).size(), "Expected 1 header row + 25 data rows");
        assertEquals(List.of("Order ID", "Customer", "Total", "Order Date", "Status"), readRows(run1).get(0));
    }

    @Test
    void nullableColumnRespectsBlankProbability() throws IOException {
        List<ColumnSpec> allBlank = List.of(ColumnSpec.text("Notes").withBlankProbability(1.0));
        byte[] bytes = generator.generateSample(allBlank, 10, 7L);
        List<List<String>> rows = readRows(bytes);

        for (int i = 1; i < rows.size(); i++) {
            assertEquals("", rows.get(i).get(0), "Row " + i + " should be blank when blankProbability=1.0");
        }
    }

    @Test
    void writeToFileAndReadBackAsCsv(@TempDir Path tempDir) throws IOException {
        byte[] bytes = generator.generate(
                List.of("Name", "Note"),
                List.of(List.of("Alice", "Hello, \"World\""))
        );
        Path out = generator.writeToFile(bytes, tempDir.resolve("sample.xlsx"));

        String csv = WorkbookCsvReader.toCsv(out);
        assertEquals("Name,Note\nAlice,\"Hello, \"\"World\"\"\"", csv);
    }

    @Test
    void columnSpecValidationRejectsInvalidRanges() {
        assertThrows(IllegalArgumentException.class, () -> ColumnSpec.integer("Id", 20, 10));
        assertThrows(IllegalArgumentException.class, () -> ColumnSpec.decimal("Price", 5.0, 1.0));
        assertThrows(IllegalArgumentException.class,
                () -> ColumnSpec.date("D", LocalDate.of(2026, 5, 1), LocalDate.of(2026, 4, 1)));
        assertThrows(IllegalArgumentException.class, () -> ColumnSpec.choice("Status", List.of()));
        assertThrows(IllegalArgumentException.class, () -> ColumnSpec.text("T").withBlankProbability(1.5));
    }

    private List<List<String>> readRows(byte[] xlsxBytes) throws IOException {
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsxBytes))) {
            Sheet sheet = wb.getSheetAt(0);
            java.util.ArrayList<List<String>> result = new java.util.ArrayList<>();
            for (Row row : sheet) {
                java.util.ArrayList<String> cells = new java.util.ArrayList<>();
                for (int c = 0; c < row.getLastCellNum(); c++) {
                    cells.add(row.getCell(c).getStringCellValue());
                }
                result.add(cells);
            }
            return result;
        }
    }
}
