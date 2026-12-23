package com.topicmatching.common.table;

import static com.topicmatching.support.TableFiles.csv;
import static com.topicmatching.support.TableFiles.xlsx;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.Charset;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.error.ErrorItem;
import com.topicmatching.support.TableFiles;

class TableFileTests {

    @ParameterizedTest
    @ValueSource(strings = {"people.xlsx", "people.csv", "PEOPLE.CSV"})
    @DisplayName("按表头识别列：列的顺序不限，忽略其他列，跳过空行，去掉首尾空白；行号与 Excel 一致")
    void readsRowsByTheirHeaders(String filename) {
        List<TableRow> rows = read(filename, TableFiles.content(filename,
                "备注, 职称 ,工号,备注", "x,教授,\u3000T1\u00a0,", "", " ,,,", ",,T2", "x,,,"));

        assertThat(rows).containsExactly(
                new TableRow(2, Map.of("工号", "T1", "职称", "教授")), new TableRow(5, Map.of("工号", "T2")),
                new TableRow(6, Map.of()));
        assertThat(rows.get(1).get("职称")).isEmpty();
    }

    @Test
    @DisplayName("CSV 可以带 BOM；引号内的换行不影响之后的行号")
    void readsCsvLikeExcel() {
        assertThat(read("a.csv", csv("\uFEFF工号,职称", "T1,\"教授,\n博导\"", "T2,"))).containsExactly(
                new TableRow(2, Map.of("工号", "T1", "职称", "教授,\n博导")), new TableRow(3, Map.of("工号", "T2")));
    }

    @Test
    @Timeout(5)
    @DisplayName("表头之外的单元格不占用内存：每行只在最后一列有内容的小文件，按没有数据处理")
    void ignoresCellsFarBeyondTheHeader() throws Exception {
        byte[] content;
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            XSSFSheet sheet = workbook.createSheet();
            sheet.createRow(0).createCell(0).setCellValue("工号");
            IntStream.range(1, 20_000).forEach(row -> sheet.createRow(row).createCell(16_383).setCellValue("x"));
            content = TableFiles.bytes(workbook);
        }

        assertThatThrownBy(() -> read("a.xlsx", content)).isInstanceOfSatisfying(BusinessException.class,
                exception -> assertThat(exception.getErrors()).extracting(ErrorItem::reason)
                        .containsExactly("文件中没有数据"));
    }

    @Test
    @Timeout(5)
    @DisplayName("单元格中间有很长的空白时，读取的耗时仍与长度成正比")
    void readsLongBlanksInLinearTime() {
        String text = "a" + " ".repeat(1_000_000) + "b";

        assertThat(read("a.csv", csv("工号", text))).extracting(row -> row.get("工号")).containsExactly(text);
    }

    @Test
    @DisplayName("Excel 中的数字按显示的内容读取；11 位以上的整数取全部数字，超过 15 位的已不精确，不还原")
    void readsNumbersAsExcelShowsThem() throws Exception {
        byte[] content;
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            CellStyle fourDigits = workbook.createCellStyle();
            fourDigits.setDataFormat(workbook.createDataFormat().getFormat("0000"));
            Row[] rows = IntStream.range(0, 6).mapToObj(workbook.createSheet()::createRow).toArray(Row[]::new);
            rows[0].createCell(0).setCellValue("工号");
            rows[1].createCell(0).setCellValue(20230001);
            rows[2].createCell(0).setCellValue(202301010101d);
            rows[3].createCell(0).setCellValue(7);
            rows[3].getCell(0).setCellStyle(fourDigits);
            rows[4].createCell(0).setCellFormula("A2+1");
            workbook.getCreationHelper().createFormulaEvaluator().evaluateAll();
            rows[5].createCell(0).setCellValue(123456789012345678d);
            content = TableFiles.bytes(workbook);
        }

        assertThat(read("a.xlsx", content)).extracting(row -> row.get("工号"))
                .containsExactly("20230001", "202301010101", "0007", "20230002", "1.23457E+17");
    }

    static Stream<Arguments> invalidFiles() {
        String[] tooMany = IntStream.rangeClosed(0, TableFile.MAX_ROWS + 1)
                .mapToObj(number -> number == 0 ? "工号" : "T" + number).toArray(String[]::new);
        return Stream.of(
                Arguments.of("a.xls", xlsx("工号", "T1"), "只接受"),
                Arguments.of("no-extension", csv("工号", "T1"), "只接受"),
                Arguments.of("a.csv", "工号\r\n张三".getBytes(Charset.forName("GBK")), "不是 UTF-8"),
                Arguments.of("a.csv", xlsx("工号", "T1"), "不是 UTF-8"),
                Arguments.of("a.xlsx", csv("工号", "T1"), "已损坏"),
                Arguments.of("a.xlsx", new byte[0], "已损坏"),
                Arguments.of("a.csv", csv("工号", "\"T1\"x"), "已损坏"),
                Arguments.of("a.csv", new byte[0], "缺少表头“工号”"),
                Arguments.of("a.csv", csv("职称", "教授"), "缺少表头“工号”"),
                Arguments.of("a.xlsx", xlsx("", "工号", "T1"), "缺少表头“工号”"),
                Arguments.of("a.csv", csv("工号,职称,职称", "T1,a,b"), "表头“职称”重复"),
                Arguments.of("a.xlsx", xlsx("工号", " "), "没有数据"),
                Arguments.of("a.csv", csv(tooMany), "最多 5000 行"));
    }

    @ParameterizedTest(name = "{0} {2}")
    @MethodSource("invalidFiles")
    @DisplayName("AC-46 格式、编码、表头不对，没有数据或行数过多：IMPORT_INVALID，文件级错误，不带行号")
    void reportsErrorsOfTheFile(String filename, byte[] content, String reason) {
        assertThatThrownBy(() -> read(filename, content)).isInstanceOfSatisfying(BusinessException.class, ex -> {
            assertThat(ex.getCode()).isEqualTo(ErrorCode.IMPORT_INVALID);
            assertThat(ex.getErrors()).singleElement().satisfies(error -> {
                assertThat(error.row()).isNull();
                assertThat(error.reason()).contains(reason);
            });
        });
    }

    @Test
    @DisplayName("5000 行可以读取")
    void readsTheLargestTable() {
        String[] lines = IntStream.rangeClosed(0, TableFile.MAX_ROWS)
                .mapToObj(number -> number == 0 ? "工号" : "T" + number).toArray(String[]::new);

        assertThat(read("a.xlsx", xlsx(lines))).hasSize(TableFile.MAX_ROWS).last()
                .isEqualTo(new TableRow(TableFile.MAX_ROWS + 1, Map.of("工号", "T5000")));
    }

    private static List<TableRow> read(String filename, byte[] content) {
        return TableFile.read(new MockMultipartFile("file", filename, null, content), List.of("工号"), List.of("职称"));
    }
}
