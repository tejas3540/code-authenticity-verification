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
class FlywayMigrationRecoveryMySqlTest {

    @Container
    private static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.0.36")
            .withDatabaseName("vericode_recovery_test")
            .withUsername("vericode")
            .withPassword("test-password");

    @Test
    void repairsFailedVersionedMigrationAndRetriesWithoutLosingConflictingTableData()
            throws Exception {
        try (Connection connection = DriverManager.getConnection(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
             Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE assessment_attempts (
                        id INT NOT NULL PRIMARY KEY,
                        legacy_value VARCHAR(80) NOT NULL
                    )
                    """);
            statement.executeUpdate("""
                    INSERT INTO assessment_attempts (id, legacy_value)
                    VALUES (1, 'preserve-after-recovery')
                    """);
        }

        FluentConfiguration configuration = Flyway.configure()
                .dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .locations("classpath:db/migration");
        new FlywayMigrationConfiguration()
                .safeBaselineForExistingSchemas()
                .customize(configuration);

        Flyway flyway = configuration.load();

        assertThrows(FlywayException.class, flyway::migrate,
                "V1 must fail when its target table already exists");

        assertEquals(1, countFailedMigrations(),
                "Flyway must record the failed versioned migration");

        try (Connection connection = DriverManager.getConnection(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
             Statement statement = connection.createStatement()) {
            statement.execute("""
                    RENAME TABLE assessment_attempts TO legacy_assessment_attempts
                    """);
        }

        flyway.repair();
        assertEquals(0, countFailedMigrations(),
                "Repair must remove the failed migration record");

        flyway.migrate();

        assertEquals("1", flyway.info().current().getVersion().getVersion());
        assertEquals(0, flyway.info().pending().length);

        try (Connection connection = DriverManager.getConnection(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
             Statement statement = connection.createStatement();
             ResultSet legacy = statement.executeQuery("""
                     SELECT legacy_value
                     FROM legacy_assessment_attempts
                     WHERE id = 1
                     """)) {
            assertTrue(legacy.next());
            assertEquals("preserve-after-recovery", legacy.getString("legacy_value"));
        }

        try (Connection connection = DriverManager.getConnection(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
             Statement statement = connection.createStatement();
             ResultSet migrated = statement.executeQuery("""
                     SELECT COUNT(*)
                     FROM information_schema.tables
                     WHERE table_schema = DATABASE()
                       AND table_name = 'assessment_attempts'
                     """)) {
            assertTrue(migrated.next());
            assertEquals(1, migrated.getInt(1),
                    "V1 must create the application table after repair");
        }
    }

    private int countFailedMigrations() throws Exception {
        try (Connection connection = DriverManager.getConnection(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("""
                     SELECT COUNT(*)
                     FROM flyway_schema_history
                     WHERE success = 0
                     """)) {
            assertTrue(result.next());
            return result.getInt(1);
        }
    }
}
