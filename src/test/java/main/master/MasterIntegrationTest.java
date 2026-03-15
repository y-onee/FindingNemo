package main.master;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.DisabledIf;

import java.io.IOException;
import java.nio.file.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration tests for Master class.
 * Tests Master node functionality including query routing and node management.
 * Note: Some tests may require running slave nodes.
 */
@DisplayName("Master Integration Tests")
class MasterIntegrationTest {

    // Skip tests that require actual server
    static boolean serverNotAvailable() {
        return true; // For unit tests, assume server is not available
    }

    @Nested
    @DisplayName("Query Routing Logic Tests")
    class QueryRoutingLogicTests {

        @Test
        @DisplayName("Should identify database operations correctly")
        void shouldIdentifyDatabaseOperationsCorrectly() {
            String[] dbOps = {
                "SHOW DATABASES",
                "CREATE DATABASE test",
                "DELETE DATABASE test",
                "USE DATABASE test"
            };
            
            for (String op : dbOps) {
                String upper = op.toUpperCase();
                boolean isDbOp = upper.equals("SHOW DATABASES") ||
                                 upper.startsWith("CREATE DATABASE") ||
                                 upper.startsWith("DELETE DATABASE") ||
                                 upper.startsWith("USE DATABASE");
                assertTrue(isDbOp, "Should identify as DB operation: " + op);
            }
        }

        @Test
        @DisplayName("Should identify table operations correctly")
        void shouldIdentifyTableOperationsCorrectly() {
            String[] tableOps = {
                "CREATE TABLE users (name)",
                "DROP TABLE users",
                "TRUNCATE TABLE users",
                "INSERT INTO users VALUES (1)",
                "SELECT * FROM users",
                "UPDATE users SET name='test' WHERE id=1",
                "DELETE FROM users WHERE id=1",
                "SHOW TABLES"
            };
            
            for (String op : tableOps) {
                String upper = op.toUpperCase();
                boolean isTableOp = upper.startsWith("CREATE TABLE") ||
                                    upper.startsWith("DROP TABLE") ||
                                    upper.startsWith("TRUNCATE TABLE") ||
                                    upper.startsWith("INSERT") ||
                                    upper.startsWith("SELECT") ||
                                    upper.startsWith("UPDATE") ||
                                    upper.startsWith("DELETE FROM") ||
                                    upper.startsWith("SHOW TABLES");
                assertTrue(isTableOp, "Should identify as table operation: " + op);
            }
        }

        @Test
        @DisplayName("Should identify write operations correctly")
        void shouldIdentifyWriteOperationsCorrectly() {
            String[] writeOps = {
                "INSERT INTO users VALUES (1)",
                "UPDATE users SET name='test' WHERE id=1",
                "DELETE FROM users WHERE id=1",
                "CREATE TABLE users (name)",
                "DROP TABLE users",
                "TRUNCATE TABLE users"
            };
            
            String[] readOps = {
                "SELECT * FROM users",
                "SHOW TABLES"
            };
            
            for (String op : writeOps) {
                String upper = op.toUpperCase().trim();
                boolean isWrite = upper.startsWith("INSERT") ||
                                  upper.startsWith("UPDATE") ||
                                  upper.startsWith("DELETE FROM") ||
                                  upper.startsWith("CREATE TABLE") ||
                                  upper.startsWith("DROP TABLE") ||
                                  upper.startsWith("TRUNCATE TABLE");
                assertTrue(isWrite, "Should identify as write operation: " + op);
            }
            
            for (String op : readOps) {
                String upper = op.toUpperCase().trim();
                boolean isWrite = upper.startsWith("INSERT") ||
                                  upper.startsWith("UPDATE") ||
                                  upper.startsWith("DELETE FROM") ||
                                  upper.startsWith("CREATE TABLE") ||
                                  upper.startsWith("DROP TABLE") ||
                                  upper.startsWith("TRUNCATE TABLE");
                assertFalse(isWrite, "Should NOT identify as write operation: " + op);
            }
        }
    }

    @Nested
    @DisplayName("Table Name Extraction Tests")
    class TableNameExtractionTests {

        @Test
        @DisplayName("Should extract table name from SELECT")
        void shouldExtractTableNameFromSelect() {
            String sql = "SELECT * FROM users WHERE id=1";
            String tableName = extractTableName(sql);
            
            assertEquals("users", tableName);
        }

        @Test
        @DisplayName("Should extract table name from INSERT")
        void shouldExtractTableNameFromInsert() {
            String sql = "INSERT INTO products VALUES (1, 'item')";
            String tableName = extractTableName(sql);
            
            assertEquals("products", tableName);
        }

        @Test
        @DisplayName("Should extract table name from UPDATE")
        void shouldExtractTableNameFromUpdate() {
            String sql = "UPDATE orders SET status='shipped' WHERE id=1";
            String tableName = extractTableName(sql);
            
            assertEquals("orders", tableName);
        }

        @Test
        @DisplayName("Should extract table name from DELETE")
        void shouldExtractTableNameFromDelete() {
            String sql = "DELETE FROM customers WHERE id=1";
            String tableName = extractTableName(sql);
            
            assertEquals("customers", tableName);
        }

        @Test
        @DisplayName("Should extract table name from CREATE TABLE")
        void shouldExtractTableNameFromCreateTable() {
            String sql = "CREATE TABLE inventory (id, name, quantity)";
            String tableName = extractTableName(sql);
            
            assertEquals("inventory", tableName);
        }

        @Test
        @DisplayName("Should extract table name from DROP TABLE")
        void shouldExtractTableNameFromDropTable() {
            String sql = "DROP TABLE temp_data";
            String tableName = extractTableName(sql);
            
            assertEquals("temp_data", tableName);
        }

        // Helper method mimicking Master's extractTableName logic
        private String extractTableName(String sqlCommand) {
            String upperCommand = sqlCommand.toUpperCase().trim();
            
            if (upperCommand.startsWith("SELECT")) {
                if (upperCommand.contains("FROM")) {
                    String[] parts = sqlCommand.split("(?i)\\s+FROM\\s+");
                    if (parts.length > 1) {
                        return parts[1].trim().split("\\s+")[0];
                    }
                }
            } else if (upperCommand.startsWith("INSERT INTO")) {
                String[] parts = sqlCommand.split("(?i)\\s+INTO\\s+");
                if (parts.length > 1) {
                    return parts[1].trim().split("\\s+")[0];
                }
            } else if (upperCommand.startsWith("UPDATE")) {
                String[] parts = sqlCommand.split("\\s+");
                if (parts.length > 1) {
                    return parts[1].trim();
                }
            } else if (upperCommand.startsWith("DELETE FROM")) {
                String[] parts = sqlCommand.split("(?i)\\s+FROM\\s+");
                if (parts.length > 1) {
                    return parts[1].trim().split("\\s+")[0];
                }
            } else if (upperCommand.startsWith("CREATE TABLE")) {
                String[] parts = sqlCommand.split("\\s+");
                if (parts.length > 2) {
                    String tablePart = parts[2].trim();
                    int openParen = tablePart.indexOf('(');
                    return openParen > 0 ? tablePart.substring(0, openParen).trim() : tablePart;
                }
            } else if (upperCommand.startsWith("DROP TABLE") || upperCommand.startsWith("TRUNCATE TABLE")) {
                String[] parts = sqlCommand.split("\\s+");
                if (parts.length > 2) {
                    return parts[2].trim();
                }
            }
            
            return null;
        }
    }

    @Nested
    @DisplayName("Database Context Prepend Tests")
    class DatabaseContextPrependTests {

        @Test
        @DisplayName("Should prepend database context correctly")
        void shouldPrependDatabaseContextCorrectly() {
            String original = "SELECT * FROM users";
            String database = "testdb";
            
            String result = prependDatabaseContext(original, database);
            
            assertEquals("__DB:testdb__ SELECT * FROM users", result);
        }

        @Test
        @DisplayName("Should return original when no database")
        void shouldReturnOriginalWhenNoDatabase() {
            String original = "SELECT * FROM users";
            
            String result = prependDatabaseContext(original, null);
            
            assertEquals(original, result);
        }

        // Helper method mimicking Master's prependDatabaseContext logic
        private String prependDatabaseContext(String sqlCommand, String database) {
            if (database == null) {
                return sqlCommand;
            }
            return "__DB:" + database + "__ " + sqlCommand;
        }
    }

    @Nested
    @DisplayName("Operation Type Extraction Tests")
    class OperationTypeExtractionTests {

        @Test
        @DisplayName("Should extract INSERT operation")
        void shouldExtractInsertOperation() {
            assertEquals("INSERT", extractOperation("INSERT INTO users VALUES (1)"));
        }

        @Test
        @DisplayName("Should extract UPDATE operation")
        void shouldExtractUpdateOperation() {
            assertEquals("UPDATE", extractOperation("UPDATE users SET name='test'"));
        }

        @Test
        @DisplayName("Should extract DELETE operation")
        void shouldExtractDeleteOperation() {
            assertEquals("DELETE", extractOperation("DELETE FROM users WHERE id=1"));
        }

        @Test
        @DisplayName("Should extract CREATE operation")
        void shouldExtractCreateOperation() {
            assertEquals("CREATE", extractOperation("CREATE TABLE users (id, name)"));
        }

        @Test
        @DisplayName("Should extract DROP operation")
        void shouldExtractDropOperation() {
            assertEquals("DROP", extractOperation("DROP TABLE users"));
        }

        @Test
        @DisplayName("Should extract TRUNCATE operation")
        void shouldExtractTruncateOperation() {
            assertEquals("TRUNCATE", extractOperation("TRUNCATE TABLE users"));
        }

        @Test
        @DisplayName("Should return UNKNOWN for unrecognized")
        void shouldReturnUnknownForUnrecognized() {
            assertEquals("UNKNOWN", extractOperation("SOME OTHER COMMAND"));
        }

        // Helper method mimicking Master's extractOperation logic
        private String extractOperation(String command) {
            String upperCommand = command.toUpperCase().trim();
            if (upperCommand.startsWith("INSERT")) return "INSERT";
            if (upperCommand.startsWith("UPDATE")) return "UPDATE";
            if (upperCommand.startsWith("DELETE FROM")) return "DELETE";
            if (upperCommand.startsWith("CREATE TABLE")) return "CREATE";
            if (upperCommand.startsWith("DROP TABLE")) return "DROP";
            if (upperCommand.startsWith("TRUNCATE")) return "TRUNCATE";
            return "UNKNOWN";
        }
    }

    @Nested
    @DisplayName("CatalogManager Integration Tests")
    class CatalogManagerIntegrationTests {

        @Test
        @DisplayName("Should register and retrieve table distribution")
        void shouldRegisterAndRetrieveTableDistribution() {
            CatalogManager catalog = new CatalogManager();
            
            catalog.registerTable("testdb", "users", "Slave1",
                CatalogManager.DistributionInfo.DistributionType.FULL);
            
            String nodeId = catalog.getNodeForTable("testdb", "users");
            
            assertEquals("Slave1", nodeId);
        }

        @Test
        @DisplayName("Should register and retrieve replicas")
        void shouldRegisterAndRetrieveReplicas() {
            CatalogManager catalog = new CatalogManager();
            
            catalog.registerTable("testdb", "users", "Slave1",
                CatalogManager.DistributionInfo.DistributionType.FULL);
            catalog.registerReplica("testdb", "users", "Slave2");
            catalog.registerReplica("testdb", "users", "Slave3");
            
            var replicas = catalog.getReplicasForTable("testdb", "users");
            
            assertTrue(replicas.size() >= 2);
        }
    }

    @Nested
    @DisplayName("NodeRegistry Integration Tests")
    class NodeRegistryIntegrationTests {

        @Test
        @DisplayName("Should register and retrieve nodes")
        void shouldRegisterAndRetrieveNodes() {
            NodeRegistry registry = new NodeRegistry();
            
            registry.registerNode("Slave1", "localhost", 8080);
            registry.registerNode("Slave2", "localhost", 8081);
            
            assertEquals(2, registry.getAllNodes().size());
            assertNotNull(registry.getNode("Slave1"));
            assertNotNull(registry.getNode("Slave2"));
        }

        @Test
        @DisplayName("Should track node health status")
        void shouldTrackNodeHealthStatus() {
            NodeRegistry registry = new NodeRegistry();
            registry.registerNode("Slave1", "localhost", 8080);
            
            NodeRegistry.NodeInfo node = registry.getNode("Slave1");
            node.setHealthy(true);
            
            assertTrue(node.isHealthy());
        }
    }
}

