package com.topicmatching;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;
import java.util.Map;
import java.util.Properties;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import com.topicmatching.support.PingMapper;
import com.zaxxer.hikari.HikariDataSource;

@SpringBootTest
@ActiveProfiles("test")
class DatabaseSmokeTests {

    @Autowired
    private PingMapper pingMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DataSource dataSource;

    @Test
    void myBatisMapperRunsAgainstMySql() {
        assertThat(pingMapper.ping()).isEqualTo(1);
    }

    @Test
    void connectionsUseTheSessionSettingsFromTheDecisionRecords() {
        Map<String, Object> session = jdbcTemplate.queryForMap("""
                SELECT @@session.time_zone AS time_zone,
                       @@session.transaction_isolation AS isolation,
                       @@session.innodb_lock_wait_timeout AS lock_wait_timeout,
                       @@session.sql_mode AS sql_mode,
                       DATABASE() AS database_name
                """);

        assertThat(session.get("time_zone")).isEqualTo("+00:00");
        assertThat(session.get("isolation")).isEqualTo("READ-COMMITTED");
        assertThat(((Number) session.get("lock_wait_timeout")).intValue()).isEqualTo(5);
        assertThat((String) session.get("sql_mode")).contains("STRICT_TRANS_TABLES", "ONLY_FULL_GROUP_BY");
        assertThat((String) session.get("database_name")).endsWith("_test");
    }

    /**
     * The CI server sets the same values globally, so the session check above cannot notice
     * a lost per-connection setting there. This checks the pool configuration itself.
     */
    @Test
    void connectionPoolAppliesTheSessionSettingsItself() throws SQLException {
        HikariDataSource hikari = dataSource.unwrap(HikariDataSource.class);
        Properties driverProperties = hikari.getDataSourceProperties();

        assertThat(hikari.getTransactionIsolation()).isEqualTo("TRANSACTION_READ_COMMITTED");
        assertThat(hikari.getConnectionInitSql())
                .contains("innodb_lock_wait_timeout = 5", "STRICT_TRANS_TABLES", "ONLY_FULL_GROUP_BY");
        assertThat(String.valueOf(driverProperties.get("connectionTimeZone"))).isEqualTo("UTC");
        assertThat(String.valueOf(driverProperties.get("forceConnectionTimeZoneToSession"))).isEqualTo("true");
        assertThat(String.valueOf(driverProperties.get("preserveInstants"))).isEqualTo("true");
    }
}
