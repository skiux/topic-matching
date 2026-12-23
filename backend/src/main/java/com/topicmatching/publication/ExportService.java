package com.topicmatching.publication;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.batch.BatchGuard;
import com.topicmatching.batch.RoundService;
import com.topicmatching.common.config.AppProperties;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.oplog.EntityType;
import com.topicmatching.oplog.OperationLog;
import com.topicmatching.oplog.OperationLogService;
import com.topicmatching.oplog.OperationType;
import com.topicmatching.person.MatchStatus;
import com.topicmatching.publication.ExportMapper.MatchedStudent;
import com.topicmatching.publication.ExportMapper.UnresolvedStudent;

import lombok.RequiredArgsConstructor;

/** The results of a batch as a spreadsheet for the administrators (FR-07). */
@Service
@RequiredArgsConstructor
class ExportService {

    private static final List<String> MATCHED =
            List.of("学号", "姓名", "专业", "班级", "题目", "教师工号", "指导教师", "来源", "确认方式", "确认或生效时间");
    private static final List<String> UNRESOLVED = List.of("学号", "姓名", "专业", "班级", "状态");
    private static final int COLUMN_WIDTH = 20 * 256;

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ExportMapper exportMapper;
    private final BatchGuard batchGuard;
    private final RoundService roundService;
    private final OperationLogService operationLogService;
    private final AppProperties appProperties;

    /**
     * An .xlsx file with both lists from one snapshot. Nothing of the batch is changed, so it is not locked and can
     * be closed.
     */
    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public byte[] export(long batchId, long actorId) {
        batchGuard.requireExists(batchId);
        if (!roundService.isAllocationClosed(batchId)) {
            throw new BusinessException(ErrorCode.STAGE_CLOSED, "调剂结束后才能导出结果");
        }
        List<List<String>> matched = exportMapper.selectMatched(batchId).stream().map(this::row).toList();
        List<List<String>> unresolved =
                exportMapper.selectUnresolved(batchId).stream().map(ExportService::row).toList();
        operationLogService.save(OperationLog.builder().batchId(batchId).actorId(actorId)
                .action(OperationType.EXPORT_RESULTS).entityType(EntityType.BATCH).entityId(batchId)
                .after(Map.of("matched", matched.size(), "unresolved", unresolved.size())).build());

        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream file = new ByteArrayOutputStream()) {
            write(workbook.createSheet("已匹配"), MATCHED, matched);
            write(workbook.createSheet("未解决"), UNRESOLVED, unresolved);
            workbook.write(file);
            return file.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private List<String> row(MatchedStudent student) {
        return List.of(student.studentNo(), student.studentName(), student.majorName(), student.className(),
                student.topicTitle(), student.teacherNo(), student.teacherName(),
                switch (student.source()) {
                    case DUAL_SELECTION -> "第 " + student.roundNo() + " 轮双选";
                    case ALLOCATION_PREFERENCE, ALLOCATION_RANDOM -> "调剂";
                    case MANUAL -> "人工";
                    case PRE_ASSIGNED -> "人工（预分配）";
                },
                switch (student.source()) {
                    case DUAL_SELECTION -> "学生确认";
                    case ALLOCATION_PREFERENCE, ALLOCATION_RANDOM -> "调剂提交生效";
                    case MANUAL -> "人工指派";
                    case PRE_ASSIGNED -> "预分配";
                },
                TIME.withZone(appProperties.businessZone()).format(student.time()));
    }

    private static List<String> row(UnresolvedStudent student) {
        return List.of(student.studentNo(), student.studentName(), student.majorName(), student.className(),
                student.matchStatus() == MatchStatus.EXCLUDED ? "已退出本批次" : "待人工指派");
    }

    /** All cells contain text, so that what users have entered is never taken for a formula (NFR-03). */
    private static void write(Sheet sheet, List<String> header, List<List<String>> rows) {
        write(sheet.createRow(0), header);
        rows.forEach(cells -> write(sheet.createRow(sheet.getLastRowNum() + 1), cells));
        for (int column = 0; column < header.size(); column++) {
            sheet.setColumnWidth(column, COLUMN_WIDTH);
        }
    }

    private static void write(Row row, List<String> cells) {
        for (int column = 0; column < cells.size(); column++) {
            row.createCell(column).setCellValue(cells.get(column));
        }
    }
}
