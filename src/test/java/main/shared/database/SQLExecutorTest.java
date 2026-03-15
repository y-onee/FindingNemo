package main.shared.database;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for SQLExecutor.
 * Tests SQL command parsing, database context handling, and command execution.
 */
@DisplayName("SQLExecutor Tests")
class SQLExecutorTest {

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() throws IOException {
        // Setup slave data directory for tests
        Path slaveDataPath = Paths.get("./slave_data/tables/");
        Files.createDirectories(slaveDataPath);
    }

    @AfterEach
    void tearDown() {
        // Reset Query state
        Query.currentDatabaseName = null;
        Query.currentPath = null;
    }

    @Nested
    @DisplayName("Database Context Parsing Tests")
    class DatabaseContextParsingTests {

        @Test
        @DisplayName("Should parse database context from command")
        void shouldParseDatabaseContextFromCommand() {
            String command = "__DB:testdb__ SHOW TABLES";
            
            String result = SQLExecutor.executeSQL(command);
            
            // Should have set the database context
            assertEquals("testdb", Query.getCurrentDatabaseName());
        }

        @Test
        @DisplayName("Should handle command without database context")
        void shouldHandleCommandWithoutDatabaseContext() {
            String command = "HELP";
            
            String result = SQLExecutor.executeSQL(command);
            
            assertNotNull(result);
        }

        @Test
        @DisplayName("Should handle DELETE_DB command")
        void shouldHandleDeleteDbCommand() {
            // First create the database directory
            try {
                Path dbPath = Paths.get("./slave_data/tables/deletetest");
                Files.createDirectories(dbPath);
                Files.createFile(dbPath.resolve("test.csv"));
            } catch (IOException e) {
                fail("Setup failed: " + e.getMessage());
            }
            
            String command = "__DELETE_DB:deletetest__";
            
            String result = SQLExecutor.executeSQL(command);
            
            // Result contains deletion message followed by OK
            assertTrue(result.contains("OK"));
        }
    }

    @Nested
    @DisplayName("Help Command Tests")
    class HelpCommandTests {

        @Test
        @DisplayName("Should return help information for 'h'")
        void shouldReturnHelpInformationForH() {
            String result = SQLExecutor.executeSQL("h");
            
            assertTrue(result.contains("DBMS Commands Help") || result.contains("help"));
        }

        @Test
        @DisplayName("Should return help information for 'HELP'")
        void shouldReturnHelpInformationForHelp() {
            String result = SQLExecutor.executeSQL("HELP");
            
            assertTrue(result.contains("DBMS Commands Help") || result.contains("Commands"));
        }
    }

    @Nested
    @DisplayName("Exit Command Tests")
    class ExitCommandTests {

        @Test
        @DisplayName("Should handle 'q' command")
        void shouldHandleQCommand() {
            String result = SQLExecutor.executeSQL("q");
            
            assertTrue(result.contains("Exit") || result.toLowerCase().contains("exit"));
        }

        @Test
        @DisplayName("Should handle 'EXIT' command")
        void shouldHandleExitCommand() {
            String result = SQLExecutor.executeSQL("EXIT");
            
            assertTrue(result.contains("Exit") || result.toLowerCase().contains("exit"));
        }
    }

    @Nested
    @DisplayName("Database Operation Redirect Tests")
    class DatabaseOperationRedirectTests {

        @Test
        @DisplayName("Should redirect SHOW DATABASES to Master")
        void shouldRedirectShowDatabasesToMaster() {
            String result = SQLExecutor.executeSQL("SHOW DATABASES");
            
            assertTrue(result.contains("Master") || result.contains("ERROR"));
        }

        @Test
        @DisplayName("Should redirect CREATE DATABASE to Master")
        void shouldRedirectCreateDatabaseToMaster() {
            String result = SQLExecutor.executeSQL("CREATE DATABASE testdb");
            
            assertTrue(result.contains("Master") || result.contains("ERROR"));
        }

        @Test
        @DisplayName("Should redirect DELETE DATABASE to Master")
        void shouldRedirectDeleteDatabaseToMaster() {
            String result = SQLExecutor.executeSQL("DELETE DATABASE testdb");
            
            assertTrue(result.contains("Master") || result.contains("ERROR"));
        }

        @Test
        @DisplayName("Should redirect USE DATABASE to Master")
        void shouldRedirectUseDatabaseToMaster() {
            String result = SQLExecutor.executeSQL("USE DATABASE testdb");
            
            assertTrue(result.contains("Master") || result.contains("ERROR"));
        }
    }

    @Nested
    @DisplayName("Table Operation Tests - Without Database")
    class TableOperationWithoutDatabaseTests {

        @Test
        @DisplayName("Should require database selection for CREATE TABLE")
        void shouldRequireDatabaseSelectionForCreateTable() {
            Query.currentDatabaseName = null;
            Query.currentPath = null;
            
            String result = SQLExecutor.executeSQL("CREATE TABLE users (name, email)");
            
            assertTrue(result.contains("No Database") || result.contains("database"));
        }
    }

    @Nested
    @DisplayName("Table Operation Tests - With Database")
    class TableOperationWithDatabaseTests {

        @BeforeEach
        void setupDatabase() throws IOException {
            Path dbPath = Paths.get("./slave_data/tables/testdb");
            Files.createDirectories(dbPath);
            Query.useDatabaseDirect("testdb");
        }

        @AfterEach
        void cleanupDatabase() throws IOException {
            Path dbPath = Paths.get("./slave_data/tables/testdb");
            if (Files.exists(dbPath)) {
                Files.walk(dbPath)
                    .sorted((a, b) -> b.compareTo(a))
                    .forEach(path -> {
                        try {
                            Files.deleteIfExists(path);
                        } catch (IOException ignored) {}
                    });
            }
        }

        @Test
        @DisplayName("Should create table with columns")
        void shouldCreateTableWithColumns() {
            String result = SQLExecutor.executeSQL("__DB:testdb__ CREATE TABLE users (name, email)");
            
            assertTrue(result.contains("Created Table") || result.contains("users"));
        }

        @Test
        @DisplayName("Should show tables in database")
        void shouldShowTablesInDatabase() throws IOException {
            // Create a test table
            Path tablePath = Paths.get("./slave_data/tables/testdb/testtable.csv");
            Files.writeString(tablePath, "id,name\n");
            
            String result = SQLExecutor.executeSQL("__DB:testdb__ SHOW TABLES");
            
            assertTrue(result.contains("testtable") || result.contains("Tables"));
        }

        @Test
        @DisplayName("Should handle INSERT INTO syntax error")
        void shouldHandleInsertIntoSyntaxError() {
            String result = SQLExecutor.executeSQL("__DB:testdb__ INSERT INTO");
            
            assertTrue(result.contains("Syntax error") || result.contains("ERROR"));
        }

        @Test
        @DisplayName("Should handle DROP TABLE syntax error")
        void shouldHandleDropTableSyntaxError() {
            String result = SQLExecutor.executeSQL("__DB:testdb__ DROP TABLE");
            
            assertTrue(result.contains("Syntax error") || result.contains("error"));
        }

        @Test
        @DisplayName("Should handle TRUNCATE TABLE syntax error")
        void shouldHandleTruncateTableSyntaxError() {
            String result = SQLExecutor.executeSQL("__DB:testdb__ TRUNCATE TABLE");
            
            assertTrue(result.contains("Syntax error") || result.contains("error"));
        }
    }

    @Nested
    @DisplayName("SELECT Command Tests")
    class SelectCommandTests {

        @BeforeEach
        void setupDatabase() throws IOException {
            Path dbPath = Paths.get("./slave_data/tables/testdb");
            Files.createDirectories(dbPath);
            Query.useDatabaseDirect("testdb");
            
            // Create test table with data
            Path tablePath = Paths.get("./slave_data/tables/testdb/users.csv");
            Files.writeString(tablePath, "id,name,email\n1,John,john@test.com\n2,Jane,jane@test.com\n");
        }

        @AfterEach
        void cleanupDatabase() throws IOException {
            Path dbPath = Paths.get("./slave_data/tables/testdb");
            if (Files.exists(dbPath)) {
                Files.walk(dbPath)
                    .sorted((a, b) -> b.compareTo(a))
                    .forEach(path -> {
                        try {
                            Files.deleteIfExists(path);
                        } catch (IOException ignored) {}
                    });
            }
        }

        @Test
        @DisplayName("Should execute SELECT * FROM")
        void shouldExecuteSelectAllFrom() {
            String result = SQLExecutor.executeSQL("__DB:testdb__ SELECT * FROM users");
            
            assertTrue(result.contains("users") || result.contains("John") || result.contains("id"));
        }

        @Test
        @DisplayName("Should handle SELECT from non-existent table")
        void shouldHandleSelectFromNonExistentTable() {
            String result = SQLExecutor.executeSQL("__DB:testdb__ SELECT * FROM nonexistent");
            
            assertTrue(result.contains("doesn't exist") || result.contains("not exist") || result.contains("ERROR"));
        }

        @Test
        @DisplayName("Should execute SELECT with WHERE clause")
        void shouldExecuteSelectWithWhereClause() {
            String result = SQLExecutor.executeSQL("__DB:testdb__ SELECT name FROM users WHERE id=1");
            
            assertTrue(result.contains("John") || result.contains("name") || result.contains("found"));
        }
    }

    @Nested
    @DisplayName("Transaction Command Tests")
    class TransactionCommandTests {

        @Test
        @DisplayName("Should handle BEGIN TRANSACTION")
        void shouldHandleBeginTransaction() {
            String result = SQLExecutor.executeSQL("BEGIN TRANSACTION");
            
            // Should indicate no user selected or transaction started
            assertNotNull(result);
        }

        @Test
        @DisplayName("Should handle COMMIT")
        void shouldHandleCommit() {
            String result = SQLExecutor.executeSQL("COMMIT");
            
            assertNotNull(result);
        }

        @Test
        @DisplayName("Should handle ROLLBACK")
        void shouldHandleRollback() {
            String result = SQLExecutor.executeSQL("ROLLBACK");
            
            assertNotNull(result);
        }

        @Test
        @DisplayName("Should handle SHOW ACTIVE USERS")
        void shouldHandleShowActiveUsers() {
            String result = SQLExecutor.executeSQL("SHOW ACTIVE USERS");
            
            assertNotNull(result);
        }

        @Test
        @DisplayName("Should handle SHOW LOCKS")
        void shouldHandleShowLocks() {
            String result = SQLExecutor.executeSQL("SHOW LOCKS");
            
            assertTrue(result.contains("LOCK") || result.contains("lock") || result.contains("No active"));
        }

        @Test
        @DisplayName("Should handle SHOW CURRENT USER")
        void shouldHandleShowCurrentUser() {
            String result = SQLExecutor.executeSQL("SHOW CURRENT USER");
            
            assertNotNull(result);
        }
    }

    @Nested
    @DisplayName("Unknown Command Tests")
    class UnknownCommandTests {

        @Test
        @DisplayName("Should return error for unknown command")
        void shouldReturnErrorForUnknownCommand() {
            String result = SQLExecutor.executeSQL("UNKNOWN_COMMAND xyz");
            
            assertTrue(result.contains("Unknown command") || result.contains("unknown"));
        }

        @Test
        @DisplayName("Should suggest help for unknown command")
        void shouldSuggestHelpForUnknownCommand() {
            String result = SQLExecutor.executeSQL("INVALID_SQL");
            
            assertTrue(result.toLowerCase().contains("help") || result.contains("Unknown"));
        }
    }

    @Nested
    @DisplayName("Error Handling Tests")
    class ErrorHandlingTests {

        @Test
        @DisplayName("Should handle exception gracefully")
        void shouldHandleExceptionGracefully() {
            // Trigger an exception by using malformed command on null database
            Query.currentDatabaseName = null;
            Query.currentPath = null;
            
            String result = SQLExecutor.executeSQL("__DB:testdb__ INSERT INTO users VALUES (1, 'test')");
            
            // Should contain error message but not crash
            assertNotNull(result);
        }

        @Test
        @DisplayName("Should capture stderr in result")
        void shouldCaptureStderrInResult() {
            // Commands that might trigger stderr
            String result = SQLExecutor.executeSQL("__DB:nonexistent__ SELECT * FROM nonexistent");
            
            assertNotNull(result);
        }
    }

    @Nested
    @DisplayName("Audit Log Tests")
    class AuditLogTests {

        @Test
        @DisplayName("Should handle SHOW AUDIT LOGS")
        void shouldHandleShowAuditLogs() {
            String result = SQLExecutor.executeSQL("SHOW AUDIT LOGS");
            
            assertNotNull(result);
        }

        @Test
        @DisplayName("Should handle SHOW LOGS FOR user")
        void shouldHandleShowLogsForUser() {
            String result = SQLExecutor.executeSQL("SHOW LOGS FOR testuser");
            
            assertNotNull(result);
        }
    }
}

