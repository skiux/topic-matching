package com.topicmatching.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/**
 * The business log tells the whole history (BR-14): the states of every application, admission and participant follow
 * each other without a gap and end with the present one. Only for data that the services have changed; participants
 * can have been inserted by a test.
 */
@Component
@RequiredArgsConstructor
public class BusinessLogCheck {

    private final JdbcClient jdbcClient;

    public void verify() {
        Map<String, String> states = new HashMap<>();
        // An admission also changes the student and, if there is one, the application
        jdbcClient.sql("""
                SELECT CONCAT(l.entity_type, ' ', l.entity_id) AS entity,
                       l.before_state ->> '$.status' AS state_before, l.after_state ->> '$.status' AS state_after, l.id
                FROM operation_log l
                WHERE l.entity_type IN ('APPLICATION', 'ADMISSION', 'PARTICIPANT')
                  AND COALESCE(l.before_state ->> '$.status', l.after_state ->> '$.status') IS NOT NULL
                UNION ALL
                SELECT CONCAT('PARTICIPANT ', l.student_id), l.before_state ->> '$.student',
                       l.after_state ->> '$.student', l.id
                FROM operation_log l
                WHERE l.entity_type = 'ADMISSION' AND l.after_state ->> '$.student' IS NOT NULL
                UNION ALL
                SELECT CONCAT('APPLICATION ', a.application_id), l.before_state ->> '$.application',
                       l.after_state ->> '$.application', l.id
                FROM operation_log l
                JOIN admission a ON a.id = l.entity_id
                WHERE l.entity_type = 'ADMISSION' AND l.after_state ->> '$.application' IS NOT NULL
                ORDER BY id
                """).query((row, number) -> {
                    String entity = row.getString("entity");
                    String before = row.getString("state_before");
                    String inserted = entity.startsWith("PARTICIPANT") && before != null ? "UNMATCHED" : null;
                    assertThat(states.getOrDefault(entity, inserted)).as("%s, entry %s", entity, row.getLong("id"))
                            .isEqualTo(before);
                    states.put(entity, row.getString("state_after"));
                    return entity;
                }).list();

        jdbcClient.sql("""
                SELECT CONCAT('APPLICATION ', id) AS entity, status FROM application
                UNION ALL SELECT CONCAT('ADMISSION ', id), status FROM admission
                UNION ALL SELECT CONCAT('PARTICIPANT ', student_id), match_status FROM batch_student
                """).query((row, number) -> {
                    String entity = row.getString("entity");
                    assertThat(states.getOrDefault(entity, "UNMATCHED")).as(entity).isEqualTo(row.getString("status"));
                    return entity;
                }).list();
    }
}
