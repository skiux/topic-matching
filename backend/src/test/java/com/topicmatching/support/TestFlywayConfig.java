package com.topicmatching.support;

import java.sql.Connection;
import java.sql.SQLException;

import javax.sql.DataSource;

import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Starts every test run from an empty schema (ADR 0005).
 * Refuses to clean a database whose name does not end with {@code _test}.
 */
@Configuration(proxyBeanMethods = false)
@Profile("test")
class TestFlywayConfig {

    private static final String TEST_DATABASE_SUFFIX = "_test";

    @Bean
    FlywayMigrationStrategy cleanThenMigrate() {
        return flyway -> {
            String database = currentDatabase(flyway.getConfiguration().getDataSource());
            if (database == null || !database.endsWith(TEST_DATABASE_SUFFIX)) {
                throw new IllegalStateException("Refusing to clean database '" + database
                        + "': test database names must end with " + TEST_DATABASE_SUFFIX);
            }
            flyway.clean();
            flyway.migrate();
        };
    }

    private static String currentDatabase(DataSource dataSource) {
        try (Connection connection = dataSource.getConnection()) {
            return connection.getCatalog();
        } catch (SQLException e) {
            throw new IllegalStateException("Cannot read the current database name", e);
        }
    }
}
