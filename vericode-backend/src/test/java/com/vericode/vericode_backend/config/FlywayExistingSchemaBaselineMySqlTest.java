package com.vericode.vericode_backend.config;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers(disabledWithoutDocker = true)
class FlywayExistingSchemaBaselineMySqlTest {

    @Container
    private static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.0.36")
            .withDatabaseName("vericode_baseline_test")
            .withUsername("vericode")
            .withPassword("test-password");

    @Test
    void baselinesExistingSchemaAtVersionZeroThenAppliesVersionOneWithoutLosingData()
            throws Exception {
        try (Connection connection = DriverManager.getConnection(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
             Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE legacy_marker (
                        id INT NOT NULL PRIMARY KEY,
                        marker_value VARCHAR(80) NOT NULL
                    )
                    """);
            statement.executeUpdate("""
                    INSERT INTO legacy_marker (id, marker_value)
                    VALUES (1, 'preserve-me')
                    """);
        }

        FluentConfiguration configuration = Flyway.configure()
                .dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .locations("classpath:db/migration");
        new FlywayMigrationConfiguration()
                .safeBaselineForExistingSchemas()
                .customize(configuration);

        Flyway flyway = configuration.load();
        flyway.migrate();

        assertEquals("1", flyway.info().current().getVersion().getVersion());
        assertEquals(0, flyway.info().pending().length);

        try (Connection connection = DriverManager.getConnection(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(
                     "SELECT marker_value FROM legacy_marker WHERE id = 1")) {
            assertTrue(result.next());
            assertEquals("preserve-me", result.getString("marker_value"));
        }

        try (Connection connection = DriverManager.getConnection(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("""
                     SELECT COUNT(*)
                     FROM information_schema.tables
                     WHERE table_schema = DATABASE()
                       AND table_name = 'assessment_attempts'
                     """)) {
            assertTrue(result.next());
            assertEquals(1, result.getInt(1),
                    "Version 1 must run after the version 0 baseline");
        }

        assertThrows(FlywayException.class, flyway::clean,
                "Production migration configuration must keep clean disabled");
    }
}
