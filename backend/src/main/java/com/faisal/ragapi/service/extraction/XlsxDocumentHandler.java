package com.faisal.ragapi.service.extraction;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * DocumentHandler for Excel (.xlsx) files.
 * Each sheet becomes one PageExtractionResult (pageNum = sheet index).
 * Rows are rendered as pipe-separated values so the LLM can read tabular data.
 */
@Component
@Slf4j
public class XlsxDocumentHandler implements DocumentHandler {

    @Override
    public boolean supports(String filename, String mimeType) {
        if (filename != null && filename.toLowerCase().endsWith(".xlsx")) return true;
        return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                .equalsIgnoreCase(mimeType);
    }

    @Override
    public List<PageExtractionResult> extract(byte[] fileBytes) throws IOException {
        List<PageExtractionResult> results = new ArrayList<>();

        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(fileBytes))) {
            DataFormatter formatter = new DataFormatter();

            for (int s = 0; s < workbook.getNumberOfSheets(); s++) {
                Sheet sheet = workbook.getSheetAt(s);
                StringBuilder sb = new StringBuilder();

                // Include sheet name as a heading so the LLM knows which sheet it is
                sb.append("Sheet: ").append(sheet.getSheetName()).append("\n");

                for (Row row : sheet) {
                    List<String> cells = new ArrayList<>();
                    for (Cell cell : row) {
                        String value = formatter.formatCellValue(cell).strip();
                        if (!value.isEmpty()) cells.add(value);
                    }
                    if (!cells.isEmpty()) sb.append(String.join(" | ", cells)).append("\n");
                }

                String sheetText = sb.toString().strip();
                if (!sheetText.isEmpty()) {
                    results.add(new PageExtractionResult(s + 1, sheetText, "XLSX"));
                }
            }

            log.info("XLSX extracted: {} sheets with data (of {} total)",
                    results.size(), workbook.getNumberOfSheets());
        }

        return results;
    }
}
