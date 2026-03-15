package main.master;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.*;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for DatabaseManager.
 * Tests database creation, deletion, selection, and table registration on Master node.
 */
@DisplayName("DatabaseManager Tests")
class DatabaseManagerTest {

    private DatabaseManager databaseManager;
    
    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        databaseManager = new DatabaseManager();
    }

    @AfterEach
    void tearDown() throws IOException {
        // Cleanup master data
        Path masterDataPath = Paths.get("./master_data/databases/");
        if (Files.exists(masterDataPath)) {
            Files.walk(masterDataPath)
                .sorted((a, b) -> b.compareTo(a))
                .forEach(path -> {
                    try {
                        if (!path.equals(masterDataPath)) {
                            Files.deleteIfExists(path);
                        }
                    } catch (IOException ignored) {}
                });
        }
    }

    @Nested
    @DisplayName("Database Creation Tests")
    class DatabaseCreationTests {

        @Test
        @DisplayName("Should create new database successfully")
        void shouldCreateNewDatabase() {
            String result = databaseManager.createDatabase("testdb");
            
            assertTrue(result.contains("Created Database"));
            assertTrue(databaseManager.databaseExists("testdb"));
        }

        @Test
        @DisplayName("Should not create duplicate database")
        void shouldNotCreateDuplicateDatabase() {
            databaseManager.createDatabase("testdb");
            String result = databaseManager.createDatabase("testdb");
            
            assertTrue(result.contains("already exists"));
        }

        @Test
        @DisplayName("Should create database directory on filesystem")
        void shouldCreateDatabaseDirectory() {
            databaseManager.createDatabase("testdb");
            
            Path dbPath = Paths.get("./master_data/databases/testdb");
            assertTrue(Files.exists(dbPath));
            assertTrue(Files.isDirectory(dbPath));
        }

        @Test
        @DisplayName("Should create metadata file for new database")
        void shouldCreateMetadataFile() {
            databaseManager.createDatabase("testdb");
            
            Path metaPath = Paths.get("./master_data/databases/testdb/_metadata.txt");
            assertTrue(Files.exists(metaPath));
        }
    }

    @Nested
    @DisplayName("Database Deletion Tests")
    class DatabaseDeletionTests {

        @Test
        @DisplayName("Should delete existing database")
        void shouldDeleteExistingDatabase() {
            databaseManager.createDatabase("testdb");
            
            String result = databaseManager.deleteDatabase("testdb");
            
            assertTrue(result.contains("Deleted Database"));
            assertFalse(databaseManager.databaseExists("testdb"));
        }

        @Test
        @DisplayName("Should return error for non-existent database deletion")
        void shouldReturnErrorForNonExistentDatabaseDeletion() {
            String result = databaseManager.deleteDatabase("nonexistent");
            
            assertTrue(result.contains("does not exist"));
        }

        @Test
        @DisplayName("Should clear current database if deleted")
        void shouldClearCurrentDatabaseIfDeleted() {
            databaseManager.createDatabase("testdb");
            databaseManager.useDatabase("testdb");
            
            databaseManager.deleteDatabase("testdb");
            
            assertNull(databaseManager.getCurrentDatabase());
        }
    }

    @Nested
    @DisplayName("Database Selection Tests")
    class DatabaseSelectionTests {

        @Test
        @DisplayName("Should select existing database")
        void shouldSelectExistingDatabase() {
            databaseManager.createDatabase("testdb");
            
            String result = databaseManager.useDatabase("testdb");
            
            assertTrue(result.contains("Using Database"));
            assertEquals("testdb", databaseManager.getCurrentDatabase());
        }

        @Test
        @DisplayName("Should return error for selecting non-existent database")
        void shouldReturnErrorForSelectingNonExistentDatabase() {
            String result = databaseManager.useDatabase("nonexistent");
            
            assertTrue(result.contains("not found"));
            assertNull(databaseManager.getCurrentDatabase());
        }

        @Test
        @DisplayName("Should allow switching between databases")
        void shouldAllowSwitchingBetweenDatabases() {
            databaseManager.createDatabase("db1");
            databaseManager.createDatabase("db2");
            
            databaseManager.useDatabase("db1");
            assertEquals("db1", databaseManager.getCurrentDatabase());
            
            databaseManager.useDatabase("db2");
            assertEquals("db2", databaseManager.getCurrentDatabase());
        }
    }

    @Nested
    @DisplayName("Database Listing Tests")
    class DatabaseListingTests {

        @Test
        @DisplayName("Should show no databases when empty")
        void shouldShowNoDatabasesWhenEmpty() {
            String result = databaseManager.showDatabases();
            
            assertTrue(result.contains("No databases found") || result.contains("0 database"));
        }

        @Test
        @DisplayName("Should list all created databases")
        void shouldListAllCreatedDatabases() {
            databaseManager.createDatabase("db1");
            databaseManager.createDatabase("db2");
            databaseManager.createDatabase("db3");
            
            String result = databaseManager.showDatabases();
            
            assertTrue(result.contains("db1"));
            assertTrue(result.contains("db2"));
            assertTrue(result.contains("db3"));
        }

        @Test
        @DisplayName("Should get all database names as set")
        void shouldGetAllDatabaseNamesAsSet() {
            databaseManager.createDatabase("db1");
            databaseManager.createDatabase("db2");
            
            Set<String> databases = databaseManager.getAllDatabases();
            
            assertEquals(2, databases.size());
            assertTrue(databases.contains("db1"));
            assertTrue(databases.contains("db2"));
        }
    }

    @Nested
    @DisplayName("Table Registration Tests")
    class TableRegistrationTests {

        @Test
        @DisplayName("Should register table in database")
        void shouldRegisterTableInDatabase() {
            databaseManager.createDatabase("testdb");
            
            databaseManager.registerTable("testdb", "users");
            
            Set<String> tables = databaseManager.getTables("testdb");
            assertTrue(tables.contains("users"));
        }

        @Test
        @DisplayName("Should register multiple tables")
        void shouldRegisterMultipleTables() {
            databaseManager.createDatabase("testdb");
            
            databaseManager.registerTable("testdb", "users");
            databaseManager.registerTable("testdb", "products");
            databaseManager.registerTable("testdb", "orders");
            
            Set<String> tables = databaseManager.getTables("testdb");
            assertEquals(3, tables.size());
        }

        @Test
        @DisplayName("Should unregister table from database")
        void shouldUnregisterTableFromDatabase() {
            databaseManager.createDatabase("testdb");
            databaseManager.registerTable("testdb", "users");
            databaseManager.registerTable("testdb", "products");
            
            databaseManager.unregisterTable("testdb", "users");
            
            Set<String> tables = databaseManager.getTables("testdb");
            assertFalse(tables.contains("users"));
            assertTrue(tables.contains("products"));
        }

        @Test
        @DisplayName("Should return empty set for non-existent database tables")
        void shouldReturnEmptySetForNonExistentDatabaseTables() {
            Set<String> tables = databaseManager.getTables("nonexistent");
            
            assertTrue(tables.isEmpty());
        }
    }

    @Nested
    @DisplayName("Database Existence Tests")
    class DatabaseExistenceTests {

        @Test
        @DisplayName("Should return true for existing database")
        void shouldReturnTrueForExistingDatabase() {
            databaseManager.createDatabase("testdb");
            
            assertTrue(databaseManager.databaseExists("testdb"));
        }

        @Test
        @DisplayName("Should return false for non-existent database")
        void shouldReturnFalseForNonExistentDatabase() {
            assertFalse(databaseManager.databaseExists("nonexistent"));
        }
    }

    @Nested
    @DisplayName("Current Database Tests")
    class CurrentDatabaseTests {

        @Test
        @DisplayName("Should return null when no database selected")
        void shouldReturnNullWhenNoDatabaseSelected() {
            assertNull(databaseManager.getCurrentDatabase());
        }

        @Test
        @DisplayName("Should return current database name after selection")
        void shouldReturnCurrentDatabaseNameAfterSelection() {
            databaseManager.createDatabase("testdb");
            databaseManager.useDatabase("testdb");
            
            assertEquals("testdb", databaseManager.getCurrentDatabase());
        }
    }
}

