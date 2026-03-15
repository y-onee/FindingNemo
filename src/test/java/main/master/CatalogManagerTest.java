package main.master;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for CatalogManager.
 * Tests catalog operations including database/table registration and replica management.
 */
@DisplayName("CatalogManager Tests")
class CatalogManagerTest {

    private CatalogManager catalogManager;

    @BeforeEach
    void setUp() {
        catalogManager = new CatalogManager();
    }

    @Nested
    @DisplayName("Database Registration Tests")
    class DatabaseRegistrationTests {

        @Test
        @DisplayName("Should register a new database successfully")
        void shouldRegisterDatabase() {
            catalogManager.registerDatabase("testdb", "Slave1");
            
            assertTrue(catalogManager.databaseExists("testdb"));
        }

        @Test
        @DisplayName("Should list registered databases")
        void shouldListDatabases() {
            catalogManager.registerDatabase("db1", "Slave1");
            catalogManager.registerDatabase("db2", "Slave2");
            
            Set<String> databases = catalogManager.listDatabases();
            
            assertEquals(2, databases.size());
            assertTrue(databases.contains("db1"));
            assertTrue(databases.contains("db2"));
        }

        @Test
        @DisplayName("Should remove database from catalog")
        void shouldRemoveDatabase() {
            catalogManager.registerDatabase("testdb", "Slave1");
            catalogManager.registerTable("testdb", "users", "Slave1", 
                CatalogManager.DistributionInfo.DistributionType.FULL);
            
            catalogManager.removeDatabase("testdb");
            
            assertFalse(catalogManager.databaseExists("testdb"));
        }

        @Test
        @DisplayName("Should return false for non-existent database")
        void shouldReturnFalseForNonExistentDatabase() {
            assertFalse(catalogManager.databaseExists("nonexistent"));
        }
    }

    @Nested
    @DisplayName("Table Registration Tests")
    class TableRegistrationTests {

        @Test
        @DisplayName("Should register a new table with distribution info")
        void shouldRegisterTable() {
            catalogManager.registerTable("testdb", "users", "Slave1",
                CatalogManager.DistributionInfo.DistributionType.FULL);
            
            assertTrue(catalogManager.tableExists("testdb", "users"));
        }

        @Test
        @DisplayName("Should get correct node for table")
        void shouldGetNodeForTable() {
            catalogManager.registerTable("testdb", "users", "Slave1",
                CatalogManager.DistributionInfo.DistributionType.FULL);
            
            String nodeId = catalogManager.getNodeForTable("testdb", "users");
            
            assertEquals("Slave1", nodeId);
        }

        @Test
        @DisplayName("Should list tables in database")
        void shouldListTablesInDatabase() {
            catalogManager.registerTable("testdb", "users", "Slave1",
                CatalogManager.DistributionInfo.DistributionType.FULL);
            catalogManager.registerTable("testdb", "products", "Slave1",
                CatalogManager.DistributionInfo.DistributionType.FULL);
            
            Set<String> tables = catalogManager.listTables("testdb");
            
            assertEquals(2, tables.size());
            assertTrue(tables.contains("users"));
            assertTrue(tables.contains("products"));
        }

        @Test
        @DisplayName("Should remove table from catalog")
        void shouldRemoveTable() {
            catalogManager.registerTable("testdb", "users", "Slave1",
                CatalogManager.DistributionInfo.DistributionType.FULL);
            
            catalogManager.removeTable("testdb", "users");
            
            assertFalse(catalogManager.tableExists("testdb", "users"));
        }

        @Test
        @DisplayName("Should return empty set for non-existent database tables")
        void shouldReturnEmptySetForNonExistentDatabase() {
            Set<String> tables = catalogManager.listTables("nonexistent");
            
            assertTrue(tables.isEmpty());
        }

        @ParameterizedTest
        @CsvSource({
            "FULL, FULL",
            "FRAGMENT, FRAGMENT",
            "REPLICA, REPLICA"
        })
        @DisplayName("Should store correct distribution type")
        void shouldStoreCorrectDistributionType(String typeStr, String expectedStr) {
            CatalogManager.DistributionInfo.DistributionType type = 
                CatalogManager.DistributionInfo.DistributionType.valueOf(typeStr);
            
            catalogManager.registerTable("testdb", "users", "Slave1", type);
            
            CatalogManager.DistributionInfo info = 
                catalogManager.getDistributionInfo("testdb", "users");
            
            assertEquals(type, info.getType());
        }
    }

    @Nested
    @DisplayName("Replica Management Tests")
    class ReplicaManagementTests {

        @Test
        @DisplayName("Should register replica for table")
        void shouldRegisterReplica() {
            catalogManager.registerTable("testdb", "users", "Slave1",
                CatalogManager.DistributionInfo.DistributionType.FULL);
            
            catalogManager.registerReplica("testdb", "users", "Slave2");
            
            assertTrue(catalogManager.hasReplicas("testdb", "users"));
        }

        @Test
        @DisplayName("Should get all replicas for table")
        void shouldGetAllReplicasForTable() {
            catalogManager.registerTable("testdb", "users", "Slave1",
                CatalogManager.DistributionInfo.DistributionType.FULL);
            catalogManager.registerReplica("testdb", "users", "Slave2");
            catalogManager.registerReplica("testdb", "users", "Slave3");
            
            List<String> replicas = catalogManager.getReplicasForTable("testdb", "users");
            
            assertTrue(replicas.size() >= 2);
            assertTrue(replicas.contains("Slave2"));
            assertTrue(replicas.contains("Slave3"));
        }

        @Test
        @DisplayName("Should not duplicate replica registration")
        void shouldNotDuplicateReplicaRegistration() {
            catalogManager.registerTable("testdb", "users", "Slave1",
                CatalogManager.DistributionInfo.DistributionType.FULL);
            
            catalogManager.registerReplica("testdb", "users", "Slave2");
            catalogManager.registerReplica("testdb", "users", "Slave2"); // Duplicate
            
            List<String> replicas = catalogManager.getReplicasForTable("testdb", "users");
            long count = replicas.stream().filter(r -> r.equals("Slave2")).count();
            
            assertEquals(1, count);
        }

        @Test
        @DisplayName("Should remove replica from table")
        void shouldRemoveReplica() {
            catalogManager.registerTable("testdb", "users", "Slave1",
                CatalogManager.DistributionInfo.DistributionType.FULL);
            catalogManager.registerReplica("testdb", "users", "Slave2");
            catalogManager.registerReplica("testdb", "users", "Slave3");
            
            catalogManager.removeReplica("testdb", "users", "Slave2");
            
            List<String> replicas = catalogManager.getReplicasForTable("testdb", "users");
            assertFalse(replicas.contains("Slave2"));
            assertTrue(replicas.contains("Slave3"));
        }

        @Test
        @DisplayName("Should return primary node when no replicas configured")
        void shouldReturnPrimaryNodeWhenNoReplicas() {
            catalogManager.registerTable("testdb", "users", "Slave1",
                CatalogManager.DistributionInfo.DistributionType.FULL);
            
            List<String> replicas = catalogManager.getReplicasForTable("testdb", "users");
            
            assertEquals(1, replicas.size());
            assertEquals("Slave1", replicas.get(0));
        }

        @Test
        @DisplayName("Should return empty list for non-existent table")
        void shouldReturnEmptyListForNonExistentTable() {
            List<String> replicas = catalogManager.getReplicasForTable("testdb", "nonexistent");
            
            assertTrue(replicas.isEmpty());
        }
    }

    @Nested
    @DisplayName("DistributionInfo Tests")
    class DistributionInfoTests {

        @Test
        @DisplayName("Should create DistributionInfo with correct values")
        void shouldCreateDistributionInfo() {
            CatalogManager.DistributionInfo info = new CatalogManager.DistributionInfo(
                "testdb", "users", "Slave1", 
                CatalogManager.DistributionInfo.DistributionType.FULL
            );
            
            assertEquals("testdb", info.getDatabaseName());
            assertEquals("users", info.getTableName());
            assertEquals("Slave1", info.getNodeId());
            assertEquals(CatalogManager.DistributionInfo.DistributionType.FULL, info.getType());
        }

        @Test
        @DisplayName("Should format DistributionInfo toString correctly")
        void shouldFormatToStringCorrectly() {
            CatalogManager.DistributionInfo info = new CatalogManager.DistributionInfo(
                "testdb", "users", "Slave1",
                CatalogManager.DistributionInfo.DistributionType.FULL
            );
            
            String str = info.toString();
            
            assertTrue(str.contains("testdb"));
            assertTrue(str.contains("users"));
            assertTrue(str.contains("Slave1"));
            assertTrue(str.contains("FULL"));
        }
    }

    @Nested
    @DisplayName("Node Lookup Tests")
    class NodeLookupTests {

        @Test
        @DisplayName("Should get node for database")
        void shouldGetNodeForDatabase() {
            catalogManager.registerTable("testdb", "users", "Slave1",
                CatalogManager.DistributionInfo.DistributionType.FULL);
            
            String nodeId = catalogManager.getNodeForDatabase("testdb");
            
            assertEquals("Slave1", nodeId);
        }

        @Test
        @DisplayName("Should return default node for database without tables")
        void shouldReturnDefaultNodeForDatabaseWithoutTables() {
            catalogManager.registerDatabase("testdb", "Slave1");
            
            String nodeId = catalogManager.getNodeForDatabase("testdb");
            
            assertEquals("Node1", nodeId); // Default fallback
        }

        @Test
        @DisplayName("Should return null for completely unknown database")
        void shouldReturnNullForUnknownDatabase() {
            String nodeId = catalogManager.getNodeForDatabase("unknown");
            
            assertNull(nodeId);
        }
    }
}

