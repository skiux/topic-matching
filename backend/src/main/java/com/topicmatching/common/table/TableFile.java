package com.topicmatching.common.table;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

/**
 * Reads an uploaded table: the first sheet of an .xlsx file, or a CSV file in UTF-8. The columns are found by
 * the names in the first row. What is wrong with the file itself is reported as IMPORT_INVALID without a row.
 */
public final class TableFile {

    static final int MAX_ROWS = 5000;
    private static final int MAX_COLUMNS = 100;

    /** Excel shows whole numbers from 12 digits on as 2.02301E+11, but keeps up to 15 digits exactly. */
    private static final double MAX_EXACT_NUMBER = 1e15;

    static {
        // A small file can unpack to gigabytes
        ZipSecureFile.setMaxEntrySize(50L << 20);
    }

    private record Line(int number, List<String> cells) {
    }

    private TableFile() {
    }

    /** Returns the rows below the header, without blank ones. Other columns of the file are ignored. */
    public static List<TableRow> read(MultipartFile file, List<String> required, List<String> optional) {
        TableErrors errors = new TableErrors();
        List<Line> lines = readLines(file, errors);
        errors.throwIfAny();

        List<String> header = !lines.isEmpty() && lines.get(0).number() == 1 ? lines.get(0).cells() : List.of();
        required.stream().filter(column -> !header.contains(column))
                .forEach(column -> errors.add("第 1 行缺少表头“" + column + "”"));
        List<String> columns = Stream.concat(required.stream(), optional.stream()).toList();
        columns.stream().filter(column -> Collections.frequency(header, column) > 1)
                .forEach(column -> errors.add("表头“" + column + "”重复"));
        errors.throwIfAny();

        // A row with text in another column only is kept, so that a missing number is noticed
        List<TableRow> rows = lines.stream().skip(1)
                .filter(line -> !line.cells().stream().allMatch(String::isEmpty))
                .map(line -> row(line, header, columns)).toList();
        if (rows.isEmpty()) {
            errors.add("文件中没有数据");
        } else if (rows.size() > MAX_ROWS) {
            errors.add("一个文件最多 " + MAX_ROWS + " 行数据，请分成几个文件导入");
        }
        errors.throwIfAny();
        return rows;
    }

    private static TableRow row(Line line, List<String> header, List<String> columns) {
        Map<String, String> cells = new HashMap<>();
        for (int index = 0; index < Math.min(header.size(), line.cells().size()); index++) {
            String text = line.cells().get(index);
            if (columns.contains(header.get(index)) && !text.isEmpty()) {
                cells.put(header.get(index), text);
            }
        }
        return new TableRow(line.number(), cells);
    }

    private static List<Line> readLines(MultipartFile file, TableErrors errors) {
        String extension = String.valueOf(StringUtils.getFilenameExtension(file.getOriginalFilename()));
        try {
            switch (extension.toLowerCase(Locale.ROOT)) {
                case "xlsx" -> {
                    return readExcel(file);
                }
                case "csv" -> {
                    return readCsv(file);
                }
                default -> errors.add("只接受 .xlsx 文件和 UTF-8 编码的 .csv 文件");
            }
        } catch (CharacterCodingException ex) {
            errors.add("CSV 文件不是 UTF-8 编码，请另存为“CSV UTF-8”或 .xlsx");
        } catch (IOException | RuntimeException ex) {
            // POI reports a damaged file with many kinds of runtime exceptions
            errors.add("文件已损坏或格式不正确，无法读取");
        }
        return List.of();
    }

    private static List<Line> readExcel(MultipartFile file) throws IOException {
        List<Line> lines = new ArrayList<>();
        DataFormatter formatter = new DataFormatter();
        try (InputStream content = file.getInputStream(); XSSFWorkbook workbook = new XSSFWorkbook(content)) {
            int columns = 0;
            for (Row row : workbook.getSheetAt(0)) {
                // Cells beyond the header are ignored. Filling each row up to a single cell in the last of the
                // 16384 columns would let a small file use up the memory.
                if (row.getRowNum() == 0) {
                    columns = Math.min(row.getLastCellNum(), MAX_COLUMNS);
                }
                List<String> cells = new ArrayList<>();
                for (int index = 0; index < Math.min(row.getLastCellNum(), columns); index++) {
                    cells.add(trim(text(formatter, row.getCell(index))));
                }
                if (cells.stream().anyMatch(cell -> !cell.isEmpty())) {
                    lines.add(new Line(row.getRowNum() + 1, cells));
                }
                // One more than allowed, with the header, is enough to refuse the file
                if (lines.size() > MAX_ROWS + 1) {
                    break;
                }
            }
        }
        return lines;
    }

    /** The text that Excel displays, but a long student number with all its digits. */
    private static String text(DataFormatter formatter, Cell cell) {
        String text = formatter.formatCellValue(cell);
        if (text.contains("E+") && isNumeric(cell)) {
            double value = cell.getNumericCellValue();
            if (value == Math.rint(value) && value < MAX_EXACT_NUMBER) {
                return String.valueOf((long) value);
            }
        }
        return text;
    }

    private static boolean isNumeric(Cell cell) {
        return switch (cell.getCellType()) {
            case NUMERIC -> true;
            case FORMULA -> cell.getCachedFormulaResultType() == CellType.NUMERIC;
            default -> false;
        };
    }

    private static List<Line> readCsv(MultipartFile file) throws IOException {
        // Unlike new String(...), a new decoder rejects bytes that are not UTF-8
        String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(file.getBytes())).toString();
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }
        // Blank lines have to count for the row numbers
        CSVFormat format = CSVFormat.DEFAULT.builder().setIgnoreEmptyLines(false).get();
        try (CSVParser parser = CSVParser.parse(text, format)) {
            return parser.stream().map(line -> new Line((int) line.getRecordNumber(),
                    line.stream().map(TableFile::trim).toList())).toList();
        }
    }

    /** Also removes the full-width and no-break spaces that come with text copied from web pages. */
    private static String trim(String text) {
        return text.replace('\u00A0', ' ').strip();
    }
}
