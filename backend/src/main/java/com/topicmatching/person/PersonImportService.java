package com.topicmatching.person;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.topicmatching.common.table.TableErrors;
import com.topicmatching.common.table.TableFile;
import com.topicmatching.common.table.TableRow;
import com.topicmatching.common.text.CollationKey;
import com.topicmatching.common.transaction.WriteTransaction;
import com.topicmatching.user.NewAccount;
import com.topicmatching.user.Role;
import com.topicmatching.user.UserService;

import lombok.RequiredArgsConstructor;

/**
 * Adds and updates students and teachers from a file (decision 0014, items 2 to 4), all of them or none.
 *
 * <p>Hashing the passwords of the new accounts takes too long for a transaction. So a file is checked twice:
 * first to find the people who need an account, then again in the transaction that writes, because the data can
 * have changed meanwhile. People are never deleted, so nobody needs an account the second time only.
 */
@Service
@RequiredArgsConstructor
public class PersonImportService {

    private static final String STUDENT_NO = "学号";
    private static final String TEACHER_NO = "工号";
    private static final String NAME = "姓名";
    private static final String MAJOR = "专业";
    private static final String CLASS_NAME = "班级";
    private static final String TITLE = "职称";
    private static final String RESEARCH_AREA = "研究方向";

    /** What a file changes. People who are in the system with the same data are in neither list. */
    private record Changes<T extends Person>(List<T> added, List<T> updated) {

        Changes() {
            this(new ArrayList<>(), new ArrayList<>());
        }

        List<String> addedNumbers() {
            return added.stream().map(Person::getNumber).toList();
        }
    }

    private final PersonMapper personMapper;
    private final MajorService majorService;
    private final UserService userService;

    static List<TableRow> readStudents(MultipartFile file) {
        return TableFile.read(file, List.of(STUDENT_NO, NAME, MAJOR, CLASS_NAME), List.of());
    }

    static List<TableRow> readTeachers(MultipartFile file) {
        return TableFile.read(file, List.of(TEACHER_NO, NAME), List.of(TITLE, RESEARCH_AREA));
    }

    /** Checks the file and returns the numbers of the students who are not in the system yet. */
    @Transactional(readOnly = true)
    public List<String> listNewStudents(List<TableRow> rows) {
        return checkStudents(rows).addedNumbers();
    }

    /** Checks the file and returns the numbers of the teachers who are not in the system yet. */
    @Transactional(readOnly = true)
    public List<String> listNewTeachers(List<TableRow> rows) {
        return checkTeachers(rows).addedNumbers();
    }

    /** @param accounts one for each of {@link #listNewStudents} */
    @WriteTransaction
    public ImportResponse saveStudents(List<TableRow> rows, List<NewAccount> accounts, long actorId) {
        Changes<Student> changes = checkStudents(rows);
        List<NewAccountResponse> created = saveAccounts(changes.added(), accounts, Role.STUDENT, actorId);
        if (!changes.added().isEmpty()) {
            personMapper.insertStudents(changes.added());
        }
        changes.updated().forEach(personMapper::updateStudent);
        return ImportResponse.of(rows.size(), changes.updated().size(), created);
    }

    /** @param accounts one for each of {@link #listNewTeachers} */
    @WriteTransaction
    public ImportResponse saveTeachers(List<TableRow> rows, List<NewAccount> accounts, long actorId) {
        Changes<Teacher> changes = checkTeachers(rows);
        List<NewAccountResponse> created = saveAccounts(changes.added(), accounts, Role.TEACHER, actorId);
        if (!changes.added().isEmpty()) {
            personMapper.insertTeachers(changes.added());
        }
        changes.updated().forEach(personMapper::updateTeacher);
        return ImportResponse.of(rows.size(), changes.updated().size(), created);
    }

    /** Also tells the people the ids of their accounts. */
    private List<NewAccountResponse> saveAccounts(List<? extends Person> people, List<NewAccount> generated,
            Role role, long actorId) {
        Map<String, NewAccount> accounts = generated.stream()
                .collect(Collectors.toMap(NewAccount::username, Function.identity()));
        Map<String, Long> userIds = userService.saveAll(
                people.stream().map(person -> accounts.get(person.getNumber())).toList(), role, actorId);
        return people.stream().map(person -> {
            person.setUserId(userIds.get(person.getNumber()));
            return new NewAccountResponse(person.getNumber(), person.getName(),
                    accounts.get(person.getNumber()).password());
        }).toList();
    }

    private Changes<Student> checkStudents(List<TableRow> rows) {
        TableErrors errors = new TableErrors();
        NumberColumn numbers = new NumberColumn(STUDENT_NO, errors);
        Set<String> usernames = takenUsernames(rows, STUDENT_NO);
        Map<String, Student> present = byNumber(personMapper.selectStudentsByNumber(NumberColumn.of(rows, STUDENT_NO)));
        Map<String, Long> majors = majorService.list().stream()
                .collect(Collectors.toMap(major -> CollationKey.of(major.getName()), Major::getId));

        Changes<Student> changes = new Changes<>();
        for (TableRow row : rows) {
            Student student = present.get(CollationKey.of(row.get(STUDENT_NO)));
            Long majorId = majors.get(CollationKey.of(row.get(MAJOR)));
            numbers.check(row);
            checkText(row, NAME, 100, errors);
            if (row.get(MAJOR).isEmpty()) {
                errors.add(row, MAJOR, "不能为空");
            } else if (majorId == null) {
                errors.add(row, MAJOR, "系统中没有这个专业");
            } else if (student != null && !majorId.equals(student.getMajorId())) {
                errors.add(row, MAJOR, "与系统中该学生的专业不同，请单独更正专业");
            }
            checkText(row, CLASS_NAME, 100, errors);

            if (student == null) {
                checkUsername(row, STUDENT_NO, usernames, errors);
                student = new Student();
                student.setNumber(row.get(STUDENT_NO));
                student.setMajorId(majorId);
                changes.added().add(student);
            } else if (!row.get(NAME).equals(student.getName())
                    || !row.get(CLASS_NAME).equals(student.getClassName())) {
                changes.updated().add(student);
            }
            student.setName(row.get(NAME));
            student.setClassName(row.get(CLASS_NAME));
        }
        errors.throwIfAny();
        return changes;
    }

    private Changes<Teacher> checkTeachers(List<TableRow> rows) {
        TableErrors errors = new TableErrors();
        NumberColumn numbers = new NumberColumn(TEACHER_NO, errors);
        Set<String> usernames = takenUsernames(rows, TEACHER_NO);
        Map<String, Teacher> present = byNumber(personMapper.selectTeachersByNumber(NumberColumn.of(rows, TEACHER_NO)));

        Changes<Teacher> changes = new Changes<>();
        for (TableRow row : rows) {
            numbers.check(row);
            checkText(row, NAME, 100, errors);
            checkLength(row, TITLE, 50, errors);
            checkLength(row, RESEARCH_AREA, 500, errors);

            Teacher teacher = present.get(CollationKey.of(row.get(TEACHER_NO)));
            if (teacher == null) {
                checkUsername(row, TEACHER_NO, usernames, errors);
                teacher = new Teacher();
                teacher.setNumber(row.get(TEACHER_NO));
                changes.added().add(teacher);
            } else if (!row.get(NAME).equals(teacher.getName()) || isNew(row.get(TITLE), teacher.getTitle())
                    || isNew(row.get(RESEARCH_AREA), teacher.getResearchArea())) {
                changes.updated().add(teacher);
            }
            teacher.setName(row.get(NAME));
            // Null keeps what the teacher has entered (decision 0014, item 4), see the SQL
            teacher.setTitle(emptyToNull(row.get(TITLE)));
            teacher.setResearchArea(emptyToNull(row.get(RESEARCH_AREA)));
        }
        errors.throwIfAny();
        return changes;
    }

    private Set<String> takenUsernames(List<TableRow> rows, String column) {
        return userService.listTaken(NumberColumn.of(rows, column)).stream()
                .map(CollationKey::of).collect(Collectors.toSet());
    }

    private static <T extends Person> Map<String, T> byNumber(List<T> people) {
        return people.stream().collect(Collectors.toMap(person -> CollationKey.of(person.getNumber()),
                Function.identity()));
    }

    /** For somebody who is not in the system as a student or teacher, whichever the file is about. */
    private static void checkUsername(TableRow row, String column, Set<String> usernames, TableErrors errors) {
        if (usernames.contains(CollationKey.of(row.get(column)))) {
            errors.add(row, column, "与管理员或另一角色的用户名相同");
        }
    }

    private static void checkText(TableRow row, String column, int maxLength, TableErrors errors) {
        if (row.get(column).isEmpty()) {
            errors.add(row, column, "不能为空");
        }
        checkLength(row, column, maxLength, errors);
    }

    private static void checkLength(TableRow row, String column, int maxLength, TableErrors errors) {
        if (row.get(column).length() > maxLength) {
            errors.add(row, column, "不能超过 " + maxLength + " 个字");
        }
    }

    private static boolean isNew(String text, String present) {
        return !text.isEmpty() && !text.equals(present);
    }

    private static String emptyToNull(String text) {
        return text.isEmpty() ? null : text;
    }
}
