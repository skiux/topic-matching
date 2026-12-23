package com.topicmatching.person;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import com.topicmatching.common.table.TableRow;
import com.topicmatching.support.ConcurrentTest;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.Race;
import com.topicmatching.support.TestData;
import com.topicmatching.user.NewAccount;

@SpringBootTest
class PersonImportServiceTests {

    @Autowired
    private PersonImportService importService;

    @Autowired
    private TestData testData;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private long admin;

    @BeforeEach
    void createData() {
        databaseCleaner.clean();
        testData.major("软件工程");
        admin = testData.admin("admin");
    }

    @Test
    @DisplayName("1000 行的学生名单在一个事务内写入，每人一个账号和一条流水")
    void savesAThousandStudents() {
        List<TableRow> rows = students(1, 1000);

        ImportResponse response = importService.saveStudents(rows, accounts(rows), admin);

        assertThat(response.created()).isEqualTo(1000);
        assertThat(count("student s JOIN sys_user u ON u.id = s.user_id AND u.username = s.student_no"))
                .isEqualTo(1000);
        assertThat(count("operation_log l JOIN sys_user u ON u.id = l.entity_id")).isEqualTo(1000);
    }

    @ConcurrentTest
    @DisplayName("同时导入部分相同的新学生：都成功，每人只建立一次，密码只出现在一个响应中")
    void concurrentImportsOfTheSamePeople() throws Exception {
        List<Callable<ImportResponse>> tasks = IntStream.range(0, 4).<Callable<ImportResponse>>mapToObj(number -> {
            List<TableRow> rows = students(1 + number * 5, 20 + number * 5);
            List<NewAccount> accounts = accounts(rows);
            return () -> importService.saveStudents(rows, accounts, admin);
        }).toList();

        List<Race.Outcome<ImportResponse>> outcomes = Race.run(tasks);

        assertThat(outcomes).allSatisfy(outcome -> assertThat(outcome.error()).isNull());
        assertThat(outcomes.stream().mapToInt(outcome -> outcome.value().created()).sum()).isEqualTo(35);
        assertThat(count("student")).isEqualTo(35);
        assertThat(outcomes.stream().flatMap(outcome -> outcome.value().accounts().stream()))
                .allSatisfy(account -> assertThat(jdbcTemplate.queryForObject(
                        "SELECT password_hash FROM sys_user WHERE username = ?", String.class, account.username()))
                        .isEqualTo("{noop}" + account.password()));
    }

    private static List<TableRow> students(int first, int last) {
        return IntStream.rangeClosed(first, last).mapToObj(number -> new TableRow(number + 1,
                Map.of("学号", "S" + number, "姓名", "学生", "专业", "软件工程", "班级", "一班"))).toList();
    }

    /** With hashes that take no time. */
    private static List<NewAccount> accounts(List<TableRow> rows) {
        return rows.stream().map(row -> row.get("学号")).map(number -> {
            String password = number + "-" + System.nanoTime();
            return new NewAccount(number, password, "{noop}" + password);
        }).toList();
    }

    private int count(String table) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, int.class);
    }
}
