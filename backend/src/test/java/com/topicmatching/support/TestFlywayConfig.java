package com.topicmatching.support;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.sql.DataSource;

import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Starts every test run from an empty schema (ADR 0005).
 * Refuses to clean unless every schema that Flyway would clean ends with {@code _test}.
 */
@Configuration(proxyBeanMethods = false)
@Profile("test")
class TestFlywayConfig {

    private static final String TEST_DATABASE_SUFFIX = "_test";

    @Bean
    FlywayMigrationStrategy cleanThenMigrate() {
        return flyway -> {
            for (String schema : schemasToClean(flyway.getConfiguration())) {
                if (schema == null || !schema.endsWith(TEST_DATABASE_SUFFIX)) {
                    throw new IllegalStateException("Refusing to clean schema '" + schema
                            + "': test database names must end with " + TEST_DATABASE_SUFFIX);
                }
            }
            flyway.clean();
            flyway.migrate();
        };
    }

    /**
     * The schemas Flyway's clean works on: the configured schemas and default schema if any,
     * otherwise the database the connection is currently using.
     */
    private static List<String> schemasToClean(org.flywaydb.core.api.configuration.Configuration configuration) {
        List<String> schemas = new ArrayList<>(Arrays.asList(configuration.getSchemas()));
        if (configuration.getDefaultSchema() != null) {
            schemas.add(configuration.getDefaultSchema());
        }
        if (schemas.isEmpty()) {
            schemas.add(currentDatabase(configuration.getDataSource()));
        }
        return schemas;
    }

    private static String currentDatabase(DataSource dataSource) {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery("SELECT DATABASE()")) {
            return resultSet.next() ? resultSet.getString(1) : null;
        } catch (SQLException e) {
            throw new IllegalStateException("Cannot read the current database name", e);
        }
    }
}
