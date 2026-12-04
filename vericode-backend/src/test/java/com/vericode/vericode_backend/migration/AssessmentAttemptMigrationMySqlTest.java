package com.vericode.vericode_backend.migration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers(disabledWithoutDocker = true)
class AssessmentAttemptMigrationMySqlTest {

    private static final Instant STARTED_AT = Instant.parse("2026-12-01T10:00:00Z");

    @Container
    private static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.0.36")
            .withDatabaseName("vericode_migration_test")
            .withUsername("vericode")
            .withPassword("test-password");

    @Test
    void migrationCreatesExpectedMySqlSchemaAndEnforcesUniqueAttemptPair() throws SQLException {
        Flyway flyway = Flyway.configure()
                .dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .locations("classpath:db/migration")
                .load();

        flyway.migrate();
        assertEquals(1, flyway.info().applied().length);
        assertEquals(0, flyway.info().pending().length);

        flyway.migrate();
        assertEquals(1, flyway.info().applied().length,
                "Running Flyway again must not reapply the versioned migration");

        try (Connection connection = DriverManager.getConnection(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())) {
            Map<String, ColumnDefinition> columns = readColumns(connection);
            assertEquals(Set.of(
                    "id", "assessment_id", "student_id",
                    "consent_at", "started_at", "deadline_at", "submitted_at"
            ), columns.keySet());

            assertTrue(columns.get("id").autoIncrement());
            assertFalse(columns.get("id").nullable());
            assertFalse(columns.get("assessment_id").nullable());
            assertFalse(columns.get("student_id").nullable());
            assertFalse(columns.get("consent_at").nullable());
            assertFalse(columns.get("started_at").nullable());
            assertFalse(columns.get("deadline_at").nullable());
            assertTrue(columns.get("submitted_at").nullable());

            Map<String, Integer> timestampPrecisions = readTimestampPrecisions(connection);
            assertEquals(Set.of("consent_at", "started_at", "deadline_at", "submitted_at"),
                    timestampPrecisions.keySet());
            for (String timestampColumn : timestampPrecisions.keySet()) {
                assertEquals(Types.TIMESTAMP, columns.get(timestampColumn).dataType());
                assertEquals(6, timestampPrecisions.get(timestampColumn),
                        timestampColumn + " must preserve microsecond precision");
            }

            Map<String, IndexDefinition> indexes = readIndexes(connection);
            IndexDefinition uniqueAttemptIndex =
                    indexes.get("uq_assessment_attempt_assessment_student");
            assertNotNull(uniqueAttemptIndex);
            assertTrue(uniqueAttemptIndex.unique());
            assertEquals(Set.of("assessment_id", "student_id"), uniqueAttemptIndex.columns());

            assertEquals(Set.of("student_id"),
                    indexes.get("idx_assessment_attempt_student").columns());
            assertEquals(Set.of("deadline_at"),
                    indexes.get("idx_assessment_attempt_deadline").columns());

            insertAttempt(connection, 101, 201);

            SQLException duplicateAttempt = assertThrows(SQLException.class,
                    () -> insertAttempt(connection, 101, 201));
            assertEquals("23000", duplicateAttempt.getSQLState());
            assertEquals(1062, duplicateAttempt.getErrorCode());

            insertAttempt(connection, 101, 202);
            insertAttempt(connection, 102, 201);

            try (Statement statement = connection.createStatement();
                 ResultSet result = statement.executeQuery(
                         "SELECT COUNT(*) FROM assessment_attempts")) {
                assertTrue(result.next());
                assertEquals(3, result.getInt(1));
            }
        }
    }

    private Map<String, ColumnDefinition> readColumns(Connection connection) throws SQLException {
        Map<String, ColumnDefinition> columns = new HashMap<>();
        DatabaseMetaData metadata = connection.getMetaData();

        try (ResultSet result = metadata.getColumns(
                connection.getCatalog(), null, "assessment_attempts", null)) {
            while (result.next()) {
                columns.put(result.getString("COLUMN_NAME"), new ColumnDefinition(
                        result.getInt("DATA_TYPE"),
                        result.getInt("NULLABLE") == DatabaseMetaData.columnNullable,
                        "YES".equalsIgnoreCase(result.getString("IS_AUTOINCREMENT"))
                ));
            }
        }

        return columns;
    }

    private Map<String, Integer> readTimestampPrecisions(Connection connection) throws SQLException {
        Map<String, Integer> precisions = new HashMap<>();
        String sql = """
                SELECT COLUMN_NAME, DATETIME_PRECISION
                FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME = 'assessment_attempts'
                  AND DATA_TYPE = 'timestamp'
                """;

        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(sql)) {
            while (result.next()) {
                precisions.put(result.getString("COLUMN_NAME"),
                        result.getInt("DATETIME_PRECISION"));
            }
        }

        return precisions;
    }

    private Map<String, IndexDefinition> readIndexes(Connection connection) throws SQLException {
        Map<String, IndexDefinition> indexes = new HashMap<>();
        DatabaseMetaData metadata = connection.getMetaData();

        try (ResultSet result = metadata.getIndexInfo(
                connection.getCatalog(), null, "assessment_attempts", false, false)) {
            while (result.next()) {
                String indexName = result.getString("INDEX_NAME");
                String columnName = result.getString("COLUMN_NAME");

                if (indexName == null || columnName == null) {
                    continue;
                }

                IndexDefinition index = indexes.computeIfAbsent(
                        indexName, ignored -> new IndexDefinition(!getNonUnique(result)));
                index.columns().add(columnName);
            }
        }

        return indexes;
    }

    private boolean getNonUnique(ResultSet result) {
        try {
            return result.getBoolean("NON_UNIQUE");
        } catch (SQLException exception) {
            throw new IllegalStateException("Unable to read MySQL index metadata", exception);
        }
    }

    private static void insertAttempt(Connection connection, int assessmentId, int studentId)
            throws SQLException {
        String sql = """
                INSERT INTO assessment_attempts
                    (assessment_id, student_id, consent_at, started_at, deadline_at)
                VALUES (?, ?, ?, ?, ?)
                """;

        Timestamp startedAt = Timestamp.from(STARTED_AT);
        Timestamp deadlineAt = Timestamp.from(STARTED_AT.plusSeconds(30 * 60L));

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, assessmentId);
            statement.setInt(2, studentId);
            statement.setTimestamp(3, startedAt);
            statement.setTimestamp(4, startedAt);
            statement.setTimestamp(5, deadlineAt);
            statement.executeUpdate();
        }
    }

    private record ColumnDefinition(
            int dataType,
            boolean nullable,
            boolean autoIncrement
    ) {
    }

    private record IndexDefinition(boolean unique, Set<String> columns) {
        private IndexDefinition(boolean unique) {
            this(unique, new HashSet<>());
        }
    }
}
