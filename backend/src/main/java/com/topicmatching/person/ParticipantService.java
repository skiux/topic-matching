package com.topicmatching.person;

import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.topicmatching.application.ApplicationService;
import com.topicmatching.batch.BatchGuard;
import com.topicmatching.batch.BatchService;
import com.topicmatching.batch.RoundService;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.table.TableErrors;
import com.topicmatching.common.table.TableFile;
import com.topicmatching.common.table.TableRow;
import com.topicmatching.common.text.CollationKey;
import com.topicmatching.common.transaction.WriteTransaction;
import com.topicmatching.common.web.PageQuery;
import com.topicmatching.oplog.EntityType;
import com.topicmatching.oplog.OperationLog;
import com.topicmatching.oplog.OperationLogService;
import com.topicmatching.oplog.OperationType;
import com.topicmatching.quota.QuotaService;

import lombok.RequiredArgsConstructor;

/**
 * The list of participants of a batch. Every change of the list or of a major locks the whole batch, because until
 * the first round starts it changes the major quotas of all topics (decision 0019, item 18). Afterwards the quotas
 * stay as they are.
 */
@Service
@RequiredArgsConstructor
public class ParticipantService {

    private static final String STUDENT_NO = "学号";

    private final ParticipantMapper participantMapper;
    private final PersonService personService;
    private final MajorService majorService;
    private final BatchGuard batchGuard;
    private final BatchService batchService;
    private final RoundService roundService;
    private final ApplicationService applicationService;
    private final QuotaService quotaService;
    private final OperationLogService operationLogService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<ParticipantDetails> list(long batchId, ParticipantQuery query, PageQuery page) {
        batchService.get(batchId);
        return participantMapper.selectPage(batchId, query, page);
    }

    @Transactional(readOnly = true)
    public long count(long batchId, ParticipantQuery query) {
        return participantMapper.count(batchId, query);
    }

    /** Adds the students of a file (MS-1). Those who are participants already stay as they are. */
    @WriteTransaction
    public ParticipantImportResponse saveAll(long batchId, MultipartFile file, long actorId) {
        batchService.get(batchId);
        List<Student> students = readStudents(file);

        batchGuard.lockExclusive(batchId);
        requireNotStarted(batchId);
        Set<Long> present = new HashSet<>(participantMapper.selectStudentIds(batchId));
        List<Student> added = students.stream().filter(student -> !present.contains(student.getId())).toList();
        if (!added.isEmpty()) {
            insert(batchId, added, MatchStatus.UNMATCHED, null, actorId);
            quotaService.recalculateMajorQuotas(batchId);
        }
        return new ParticipantImportResponse(added.size(), students.size() - added.size());
    }

    /** @param added false for a repeated request, if the same administrator has added the student before */
    public record AddedParticipant(ParticipantDetails participant, boolean added) {
    }

    /** Adds one student (MS-1, MS-2). */
    @WriteTransaction
    public AddedParticipant save(long batchId, String studentNo, String reason, long actorId) {
        batchService.get(batchId);
        Student student = personService.listStudents(List.of(studentNo)).stream().findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "系统中没有这个学号的学生"));

        batchGuard.lockExclusive(batchId);
        MatchStatus status = roundService.isAllocationClosed(batchId) ? MatchStatus.MANUAL : MatchStatus.UNMATCHED;
        Participant present = personService.getParticipant(batchId, student.getId()).orElse(null);
        boolean repeated = present != null && present.getMatchStatus() == status
                && Long.valueOf(actorId).equals(present.getAddedBy());
        if (!repeated) {
            roundService.requireNotFrozen(batchId);
            if (present != null) {
                throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "学生已在本批次的参与名单中");
            }
            insert(batchId, List.of(student), status, reason, actorId);
            if (!roundService.hasFirstRoundStarted(batchId)) {
                quotaService.recalculateMajorQuotas(batchId);
            }
        }
        return new AddedParticipant(participantMapper.selectDetails(batchId, student.getId()), !repeated);
    }

    /** Corrects the major that counts for the batch. An admission keeps the one it was made with. */
    @WriteTransaction
    public ParticipantDetails updateMajor(long batchId, long studentId, long majorId, String reason, long actorId) {
        get(batchId, studentId);
        majorService.get(majorId);

        batchGuard.lockExclusive(batchId);
        Participant participant = get(batchId, studentId);
        long before = participant.getMajorId();
        if (before != majorId) {
            roundService.requireNotFrozen(batchId);
            boolean started = roundService.hasFirstRoundStarted(batchId);
            if (started && (participant.getMatchStatus() == MatchStatus.MATCHED
                    || applicationService.hasOpenApplications(batchId, studentId))) {
                throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION,
                        "学生已有录取，或在进行中的轮次有未处理完的志愿，不能更正专业");
            }
            participant.setMajorId(majorId);
            participantMapper.updateMajor(participant);
            if (!started) {
                quotaService.recalculateMajorQuotas(batchId);
            }
            operationLogService.save(log(participant, actorId, OperationType.CORRECT_PARTICIPANT_MAJOR)
                    .before(Map.of("majorId", before)).after(Map.of("majorId", majorId)).reason(reason).build());
        }
        return participantMapper.selectDetails(batchId, studentId);
    }

    /**
     * A student without an admission no longer takes part (MS-11, MS-12). What the student has submitted is
     * cancelled.
     */
    @WriteTransaction
    public ParticipantDetails exclude(long batchId, long studentId, String reason, long actorId) {
        Participant participant = lock(batchId, studentId);
        if (!participant.hasBeenBroughtTo(MatchStatus.EXCLUDED, actorId)) {
            roundService.requireNotFrozen(batchId);
            switch (participant.getMatchStatus()) {
                case UNMATCHED, MANUAL -> applicationService.cancelForExcludedStudent(batchId, studentId);
                case MATCHED -> throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION,
                        "学生已有录取，解除后才能标记排除");
                default -> throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "学生已退出本批次");
            }
            changeStatus(participant, MatchStatus.EXCLUDED, OperationType.EXCLUDE_PARTICIPANT, reason, actorId);
        }
        return participantMapper.selectDetails(batchId, studentId);
    }

    /** An excluded student takes part again (MS-13, MS-14); the cancelled applications stay as they are. */
    @WriteTransaction
    public ParticipantDetails readmit(long batchId, long studentId, String reason, long actorId) {
        Participant participant = lock(batchId, studentId);
        MatchStatus status = roundService.isAllocationClosed(batchId) ? MatchStatus.MANUAL : MatchStatus.UNMATCHED;
        if (!participant.hasBeenBroughtTo(status, actorId)) {
            roundService.requireNotFrozen(batchId);
            if (participant.getMatchStatus() != MatchStatus.EXCLUDED) {
                throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "学生没有退出本批次");
            }
            changeStatus(participant, status, OperationType.READMIT_PARTICIPANT, reason, actorId);
        }
        return participantMapper.selectDetails(batchId, studentId);
    }

    /** Takes a student off the list (MS-15). */
    @WriteTransaction
    public void remove(long batchId, long studentId, long actorId) {
        get(batchId, studentId);

        batchGuard.lockExclusive(batchId);
        Participant participant = get(batchId, studentId);
        requireNotStarted(batchId);
        participant.requireStatus(MatchStatus.UNMATCHED);
        participantMapper.delete(participant);
        quotaService.recalculateMajorQuotas(batchId);
        operationLogService.save(log(participant, actorId, OperationType.REMOVE_PARTICIPANT)
                .before(state(participant)).build());
    }

    /** The students of an import file, in its order. */
    private List<Student> readStudents(MultipartFile file) {
        List<TableRow> rows = TableFile.read(file, List.of(STUDENT_NO), List.of());
        Map<String, Student> students = personService.listStudents(NumberColumn.of(rows, STUDENT_NO)).stream()
                .collect(Collectors.toMap(student -> CollationKey.of(student.getNumber()), Function.identity()));
        TableErrors errors = new TableErrors();
        NumberColumn numbers = new NumberColumn(STUDENT_NO, errors);
        for (TableRow row : rows) {
            if (numbers.check(row) && !students.containsKey(CollationKey.of(row.get(STUDENT_NO)))) {
                errors.add(row, STUDENT_NO, "系统中没有这个学号的学生，请先导入学生");
            }
        }
        errors.throwIfAny();
        return rows.stream().map(row -> students.get(CollationKey.of(row.get(STUDENT_NO)))).toList();
    }

    private void insert(long batchId, List<Student> students, MatchStatus status, String reason, long actorId) {
        Instant now = clock.instant();
        List<Participant> participants = students.stream().map(student -> {
            Participant participant = new Participant();
            participant.setBatchId(batchId);
            participant.setStudentId(student.getId());
            participant.setMajorId(student.getMajorId());
            participant.setMatchStatus(status);
            participant.setJoinedAt(now);
            participant.setAddedBy(actorId);
            return participant;
        }).toList();
        participantMapper.insert(participants);
        operationLogService.saveAll(participants.stream()
                .map(participant -> log(participant, actorId, OperationType.ADD_PARTICIPANT)
                        .after(state(participant)).reason(reason).build())
                .toList());
    }

    /** Enough for a change that concerns one student only. */
    private Participant lock(long batchId, long studentId) {
        get(batchId, studentId);
        batchGuard.lockShared(batchId);
        return personService.lockParticipant(batchId, studentId);
    }

    private void changeStatus(Participant participant, MatchStatus status, OperationType action, String reason,
            long actorId) {
        MatchStatus before = participant.getMatchStatus();
        participant.setMatchStatus(status);
        participant.setStatusChangedBy(actorId);
        participantMapper.updateStatus(participant);
        operationLogService.save(log(participant, actorId, action)
                .before(Map.of("status", before)).after(Map.of("status", status)).reason(reason).build());
    }

    private Participant get(long batchId, long studentId) {
        return personService.getParticipant(batchId, studentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "学生不在本批次的参与名单中"));
    }

    private void requireNotStarted(long batchId) {
        if (roundService.hasFirstRoundStarted(batchId)) {
            throw new BusinessException(ErrorCode.STAGE_CLOSED, "第一轮填报已经开始，不能导入或删除参与学生");
        }
    }

    private static Map<String, Object> state(Participant participant) {
        return Map.of("status", participant.getMatchStatus(), "majorId", participant.getMajorId());
    }

    private static OperationLog.OperationLogBuilder log(Participant participant, long actorId, OperationType action) {
        return OperationLog.builder().batchId(participant.getBatchId()).actorId(actorId).action(action)
                .entityType(EntityType.PARTICIPANT).entityId(participant.getStudentId())
                .studentId(participant.getStudentId());
    }
}
