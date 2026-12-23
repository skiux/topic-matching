package com.topicmatching.support;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/** Makes the content of import files. The columns of a line are separated by commas. */
public final class TableFiles {

    private TableFiles() {
    }

    /** In the format that the name of the file calls for: .xlsx, or CSV in UTF-8. */
    public static byte[] content(String filename, String... lines) {
        return filename.endsWith(".xlsx") ? xlsx(lines) : csv(lines);
    }

    public static byte[] csv(String... lines) {
        return String.join("\r\n", lines).getBytes(StandardCharsets.UTF_8);
    }

    /** All cells contain text. An empty line leaves the row out. */
    public static byte[] xlsx(String... lines) {
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            Sheet sheet = workbook.createSheet();
            for (int number = 0; number < lines.length; number++) {
                if (lines[number].isEmpty()) {
                    continue;
                }
                Row row = sheet.createRow(number);
                String[] cells = lines[number].split(",", -1);
                for (int column = 0; column < cells.length; column++) {
                    row.createCell(column).setCellValue(cells[column]);
                }
            }
            return bytes(workbook);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static byte[] bytes(XSSFWorkbook workbook) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        workbook.write(out);
        return out.toByteArray();
    }
}
