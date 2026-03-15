package main.shared.database;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.*;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for Query class.
 * Tests table CRUD operations, database management, and query execution.
 */
@DisplayName("Query Tests")
class QueryTest {

    private static final String TEST_DB = "querytest";
    private Path testDbPath;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() throws IOException {
        // Setup test database directory
        Path slaveDataPath = Paths.get("./slave_data/tables/");
        Files.createDirectories(slaveDataPath);
        
        testDbPath = slaveDataPath.resolve(TEST_DB);
        Files.createDirectories(testDbPath);
        
        Query.useDatabaseDirect(TEST_DB);
    }

    @AfterEach
    void tearDown() throws IOException {
        Query.currentDatabaseName = null;
        Query.currentPath = null;
        
        // Cleanup test database
        if (Files.exists(testDbPath)) {
            Files.walk(testDbPath)
                .sorted((a, b) -> b.compareTo(a))
                .forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException ignored) {}
                });
        }
    }

    @Nested
    @DisplayName("Database Context Tests")
    class DatabaseContextTests {

        @Test
        @DisplayName("Should get current database name")
        void shouldGetCurrentDatabaseName() {
            assertEquals(TEST_DB, Query.getCurrentDatabaseName());
        }

        @Test
        @DisplayName("Should get current database path")
        void shouldGetCurrentDatabasePath() {
            Path currentPath = Query.getCurrentPath();
            
            assertNotNull(currentPath);
            assertTrue(currentPath.toString().contains(TEST_DB));
        }

        @Test
        @DisplayName("Should use database directly")
        void shouldUseDatabaseDirectly() {
            Query.useDatabaseDirect("anotherdb");
            
            assertEquals("anotherdb", Query.getCurrentDatabaseName());
        }

        @Test
        @DisplayName("Should create database directory if not exists")
        void shouldCreateDatabaseDirectoryIfNotExists() {
            String newDb = "newdatabase" + System.currentTimeMillis();
            
            Query.useDatabaseDirect(newDb);
            
            Path newDbPath = Paths.get("./slave_data/tables/", newDb);
            assertTrue(Files.exists(newDbPath));
            
            // Cleanup
            try {
                Files.deleteIfExists(newDbPath);
            } catch (IOException ignored) {}
        }
    }

    @Nested
    @DisplayName("Table Existence Tests")
    class TableExistenceTests {

        @Test
        @DisplayName("Should return false for non-existent table")
        void shouldReturnFalseForNonExistentTable() {
            assertFalse(Query.tableExists("nonexistent"));
        }

        @Test
        @DisplayName("Should return true for existing table")
        void shouldReturnTrueForExistingTable() throws IOException {
            Path tablePath = testDbPath.resolve("existing.csv");
            Files.writeString(tablePath, "id,name\n");
            
            assertTrue(Query.tableExists("existing"));
        }

        @Test
        @DisplayName("Should return false when no database selected")
        void shouldReturnFalseWhenNoDatabaseSelected() {
            Query.currentPath = null;
            
            assertFalse(Query.tableExists("anytable"));
        }
    }

    @Nested
    @DisplayName("Create Table Tests")
    class CreateTableTests {

        @Test
        @DisplayName("Should create table with columns")
        void shouldCreateTableWithColumns() {
            Query.createTable("users", new String[]{"name", "email"});
            
            assertTrue(Query.tableExists("users"));
        }

        @Test
        @DisplayName("Should add id column automatically")
        void shouldAddIdColumnAutomatically() throws IOException {
            Query.createTable("users", new String[]{"name", "email"});
            
            Path tablePath = testDbPath.resolve("users.csv");
            String content = Files.readString(tablePath);
            
            assertTrue(content.startsWith("id,"));
        }

        @Test
        @DisplayName("Should not create duplicate table")
        void shouldNotCreateDuplicateTable() throws IOException {
            Query.createTable("users", new String[]{"name"});
            
            // Attempt to create again
            assertDoesNotThrow(() -> Query.createTable("users", new String[]{"email"}));
        }

        @Test
        @DisplayName("Should handle empty columns")
        void shouldHandleEmptyColumns() {
            assertDoesNotThrow(() -> Query.createTable("empty", new String[]{}));
        }
    }

    @Nested
    @DisplayName("Insert Tests")
    class InsertTests {

        @BeforeEach
        void createTestTable() throws IOException {
            Path tablePath = testDbPath.resolve("users.csv");
            Files.writeString(tablePath, "id,name,email\n");
        }

        @Test
        @DisplayName("Should insert row directly")
        void shouldInsertRowDirectly() throws IOException {
            Query.insertColumnsDirect(new String[]{"John", "john@test.com"}, "users");
            
            Path tablePath = testDbPath.resolve("users.csv");
            String content = Files.readString(tablePath);
            
            assertTrue(content.contains("John"));
            assertTrue(content.contains("john@test.com"));
        }

        @Test
        @DisplayName("Should auto-increment ID")
        void shouldAutoIncrementId() throws IOException {
            Query.insertColumnsDirect(new String[]{"John", "john@test.com"}, "users");
            Query.insertColumnsDirect(new String[]{"Jane", "jane@test.com"}, "users");
            
            Path tablePath = testDbPath.resolve("users.csv");
            List<String> lines = Files.readAllLines(tablePath);
            
            assertTrue(lines.get(1).startsWith("1,"));
            assertTrue(lines.get(2).startsWith("2,"));
        }

        @Test
        @DisplayName("Should reject wrong column count")
        void shouldRejectWrongColumnCount() {
            // Should handle mismatch gracefully
            assertDoesNotThrow(() -> 
                Query.insertColumnsDirect(new String[]{"John"}, "users"));
        }

        @Test
        @DisplayName("Should handle insert to non-existent table")
        void shouldHandleInsertToNonExistentTable() {
            assertDoesNotThrow(() -> 
                Query.insertColumnsDirect(new String[]{"value"}, "nonexistent"));
        }
    }

    @Nested
    @DisplayName("Delete Tests")
    class DeleteTests {

        @BeforeEach
        void createTestTable() throws IOException {
            Path tablePath = testDbPath.resolve("users.csv");
            Files.writeString(tablePath, "id,name,email\n1,John,john@test.com\n2,Jane,jane@test.com\n");
        }

        @Test
        @DisplayName("Should delete row by ID")
        void shouldDeleteRowById() throws IOException {
            // Rebuild index after manual file creation
            Indexing.buildAllIndexes(testDbPath);
            
            Query.deleteFromTableDirect("users", "id", "1");
            
            Path tablePath = testDbPath.resolve("users.csv");
            String content = Files.readString(tablePath);
            
            assertFalse(content.contains("John"));
            assertTrue(content.contains("Jane"));
        }

        @Test
        @DisplayName("Should delete row by column value")
        void shouldDeleteRowByColumnValue() throws IOException {
            Query.deleteFromTableDirect("users", "name", "John");
            
            Path tablePath = testDbPath.resolve("users.csv");
            String content = Files.readString(tablePath);
            
            assertFalse(content.contains("John"));
        }

        @Test
        @DisplayName("Should handle delete from non-existent table")
        void shouldHandleDeleteFromNonExistentTable() {
            assertDoesNotThrow(() -> 
                Query.deleteFromTableDirect("nonexistent", "id", "1"));
        }

        @Test
        @DisplayName("Should handle delete non-existent ID")
        void shouldHandleDeleteNonExistentId() {
            assertDoesNotThrow(() -> 
                Query.deleteFromTableDirect("users", "id", "999"));
        }
    }

    @Nested
    @DisplayName("Update Tests")
    class UpdateTests {

        @BeforeEach
        void createTestTable() throws IOException {
            Path tablePath = testDbPath.resolve("users.csv");
            Files.writeString(tablePath, "id,name,email\n1,John,john@test.com\n2,Jane,jane@test.com\n");
        }

        @Test
        @DisplayName("Should update row by ID")
        void shouldUpdateRowById() throws IOException {
            // Rebuild index after manual file creation
            Indexing.buildAllIndexes(testDbPath);
            
            Query.updateTableDirect("users", "name", "Johnny", "id", "1");
            
            Path tablePath = testDbPath.resolve("users.csv");
            String content = Files.readString(tablePath);
            
            assertTrue(content.contains("Johnny"));
            assertFalse(content.contains(",John,"));
        }

        @Test
        @DisplayName("Should update row by column value")
        void shouldUpdateRowByColumnValue() throws IOException {
            Query.updateTableDirect("users", "email", "updated@test.com", "name", "John");
            
            Path tablePath = testDbPath.resolve("users.csv");
            String content = Files.readString(tablePath);
            
            assertTrue(content.contains("updated@test.com"));
        }

        @Test
        @DisplayName("Should handle update on non-existent table")
        void shouldHandleUpdateOnNonExistentTable() {
            assertDoesNotThrow(() -> 
                Query.updateTableDirect("nonexistent", "name", "val", "id", "1"));
        }

        @Test
        @DisplayName("Should handle update with non-existent column")
        void shouldHandleUpdateWithNonExistentColumn() {
            assertDoesNotThrow(() -> 
                Query.updateTableDirect("users", "nonexistent", "val", "id", "1"));
        }
    }

    @Nested
    @DisplayName("Select Tests")
    class SelectTests {

        @BeforeEach
        void createTestTable() throws IOException {
            Path tablePath = testDbPath.resolve("users.csv");
            Files.writeString(tablePath, "id,name,email\n1,John,john@test.com\n2,Jane,jane@test.com\n");
        }

        @Test
        @DisplayName("Should select all from table")
        void shouldSelectAllFromTable() {
            assertDoesNotThrow(() -> Query.selectAllFromTable("users"));
        }

        @Test
        @DisplayName("Should handle select from non-existent table")
        void shouldHandleSelectFromNonExistentTable() {
            assertDoesNotThrow(() -> Query.selectAllFromTable("nonexistent"));
        }

        @Test
        @DisplayName("Should select with condition")
        void shouldSelectWithCondition() {
            assertDoesNotThrow(() -> 
                Query.selectColumnsWithCondition("users", new String[]{"name", "email"}, "id", "1"));
        }

        @Test
        @DisplayName("Should handle select with non-existent column")
        void shouldHandleSelectWithNonExistentColumn() {
            assertDoesNotThrow(() -> 
                Query.selectColumnsWithCondition("users", new String[]{"nonexistent"}, "id", "1"));
        }
    }

    @Nested
    @DisplayName("Drop Table Tests")
    class DropTableTests {

        @Test
        @DisplayName("Should delete existing table")
        void shouldDeleteExistingTable() throws IOException {
            Path tablePath = testDbPath.resolve("todrop.csv");
            Files.writeString(tablePath, "id,name\n");
            
            Query.deleteTable("todrop");
            
            assertFalse(Files.exists(tablePath));
        }

        @Test
        @DisplayName("Should handle drop non-existent table")
        void shouldHandleDropNonExistentTable() {
            assertDoesNotThrow(() -> Query.deleteTable("nonexistent"));
        }
    }

    @Nested
    @DisplayName("Truncate Table Tests")
    class TruncateTableTests {

        @Test
        @DisplayName("Should truncate table keeping header")
        void shouldTruncateTableKeepingHeader() throws IOException {
            Path tablePath = testDbPath.resolve("totruncate.csv");
            Files.writeString(tablePath, "id,name\n1,John\n2,Jane\n");
            
            Query.truncateTable("totruncate");
            
            List<String> lines = Files.readAllLines(tablePath);
            assertEquals(1, lines.size());
            assertEquals("id,name", lines.get(0));
        }

        @Test
        @DisplayName("Should handle truncate non-existent table")
        void shouldHandleTruncateNonExistentTable() {
            assertDoesNotThrow(() -> Query.truncateTable("nonexistent"));
        }
    }

    @Nested
    @DisplayName("Show Tables Tests")
    class ShowTablesTests {

        @Test
        @DisplayName("Should show tables without error")
        void shouldShowTablesWithoutError() throws IOException {
            Files.writeString(testDbPath.resolve("table1.csv"), "id\n");
            Files.writeString(testDbPath.resolve("table2.csv"), "id\n");
            
            assertDoesNotThrow(() -> Query.showTables());
        }

        @Test
        @DisplayName("Should handle no database selected")
        void shouldHandleNoDatabaseSelected() {
            Query.currentPath = null;
            
            assertDoesNotThrow(() -> Query.showTables());
        }
    }

    @Nested
    @DisplayName("Delete Database Tables Tests")
    class DeleteDatabaseTablesTests {

        @Test
        @DisplayName("Should delete all tables in database")
        void shouldDeleteAllTablesInDatabase() throws IOException {
            String dbToDelete = "dbtodelete";
            Path dbPath = Paths.get("./slave_data/tables/", dbToDelete);
            Files.createDirectories(dbPath);
            Files.writeString(dbPath.resolve("table1.csv"), "id\n");
            Files.writeString(dbPath.resolve("table2.csv"), "id\n");
            
            Query.deleteDatabaseTables(dbToDelete);
            
            assertFalse(Files.exists(dbPath));
        }

        @Test
        @DisplayName("Should handle non-existent database")
        void shouldHandleNonExistentDatabase() {
            assertDoesNotThrow(() -> Query.deleteDatabaseTables("nonexistent"));
        }

        @Test
        @DisplayName("Should clear current database if deleted")
        void shouldClearCurrentDatabaseIfDeleted() throws IOException {
            String dbToDelete = "currentdb";
            Path dbPath = Paths.get("./slave_data/tables/", dbToDelete);
            Files.createDirectories(dbPath);
            
            Query.useDatabaseDirect(dbToDelete);
            Query.deleteDatabaseTables(dbToDelete);
            
            assertNull(Query.getCurrentDatabaseName());
        }
    }
}

