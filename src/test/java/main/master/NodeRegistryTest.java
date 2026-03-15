package main.master;

import org.junit.jupiter.api.*;

import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for NodeRegistry.
 * Tests node registration, health management, and sync status tracking.
 */
@DisplayName("NodeRegistry Tests")
class NodeRegistryTest {

    private NodeRegistry nodeRegistry;

    @BeforeEach
    void setUp() {
        nodeRegistry = new NodeRegistry();
    }

    @Nested
    @DisplayName("Node Registration Tests")
    class NodeRegistrationTests {

        @Test
        @DisplayName("Should register a new node successfully")
        void shouldRegisterNode() {
            nodeRegistry.registerNode("Slave1", "localhost", 8080);
            
            assertTrue(nodeRegistry.hasNodes());
        }

        @Test
        @DisplayName("Should retrieve registered node by ID")
        void shouldRetrieveNodeById() {
            nodeRegistry.registerNode("Slave1", "localhost", 8080);
            
            NodeRegistry.NodeInfo node = nodeRegistry.getNode("Slave1");
            
            assertNotNull(node);
            assertEquals("Slave1", node.getNodeId());
            assertEquals("localhost", node.getHost());
            assertEquals(8080, node.getPort());
        }

        @Test
        @DisplayName("Should return null for non-existent node")
        void shouldReturnNullForNonExistentNode() {
            NodeRegistry.NodeInfo node = nodeRegistry.getNode("NonExistent");
            
            assertNull(node);
        }

        @Test
        @DisplayName("Should unregister node successfully")
        void shouldUnregisterNode() {
            nodeRegistry.registerNode("Slave1", "localhost", 8080);
            
            nodeRegistry.unregisterNode("Slave1");
            
            assertNull(nodeRegistry.getNode("Slave1"));
        }

        @Test
        @DisplayName("Should handle unregistering non-existent node gracefully")
        void shouldHandleUnregisteringNonExistentNode() {
            assertDoesNotThrow(() -> nodeRegistry.unregisterNode("NonExistent"));
        }

        @Test
        @DisplayName("Should register multiple nodes")
        void shouldRegisterMultipleNodes() {
            nodeRegistry.registerNode("Slave1", "host1", 8080);
            nodeRegistry.registerNode("Slave2", "host2", 8081);
            nodeRegistry.registerNode("Slave3", "host3", 8082);
            
            Collection<NodeRegistry.NodeInfo> nodes = nodeRegistry.getAllNodes();
            
            assertEquals(3, nodes.size());
        }
    }

    @Nested
    @DisplayName("Node Listing Tests")
    class NodeListingTests {

        @Test
        @DisplayName("Should return false when no nodes registered")
        void shouldReturnFalseWhenNoNodesRegistered() {
            assertFalse(nodeRegistry.hasNodes());
        }

        @Test
        @DisplayName("Should list all registered nodes")
        void shouldListAllNodes() {
            nodeRegistry.registerNode("Slave1", "host1", 8080);
            nodeRegistry.registerNode("Slave2", "host2", 8081);
            
            List<String> nodeList = nodeRegistry.listNodes();
            
            assertEquals(2, nodeList.size());
        }

        @Test
        @DisplayName("Should get all nodes collection")
        void shouldGetAllNodesCollection() {
            nodeRegistry.registerNode("Slave1", "host1", 8080);
            nodeRegistry.registerNode("Slave2", "host2", 8081);
            
            Collection<NodeRegistry.NodeInfo> nodes = nodeRegistry.getAllNodes();
            
            assertEquals(2, nodes.size());
        }
    }

    @Nested
    @DisplayName("NodeInfo Tests")
    class NodeInfoTests {

        @Test
        @DisplayName("Should construct NodeInfo with correct values")
        void shouldConstructNodeInfoCorrectly() {
            NodeRegistry.NodeInfo node = new NodeRegistry.NodeInfo("Slave1", "localhost", 8080);
            
            assertEquals("Slave1", node.getNodeId());
            assertEquals("localhost", node.getHost());
            assertEquals(8080, node.getPort());
            assertFalse(node.isHealthy()); // Default state
            assertTrue(node.isInSync());   // Default assumption
        }

        @Test
        @DisplayName("Should generate correct base URL")
        void shouldGenerateCorrectBaseUrl() {
            NodeRegistry.NodeInfo node = new NodeRegistry.NodeInfo("Slave1", "localhost", 8080);
            
            assertEquals("http://localhost:8080", node.getBaseUrl());
        }

        @Test
        @DisplayName("Should update health status")
        void shouldUpdateHealthStatus() {
            NodeRegistry.NodeInfo node = new NodeRegistry.NodeInfo("Slave1", "localhost", 8080);
            
            node.setHealthy(true);
            
            assertTrue(node.isHealthy());
            assertTrue(node.getLastHealthCheck() > 0);
        }

        @Test
        @DisplayName("Should update sync status")
        void shouldUpdateSyncStatus() {
            NodeRegistry.NodeInfo node = new NodeRegistry.NodeInfo("Slave1", "localhost", 8080);
            
            node.setInSync(false);
            
            assertFalse(node.isInSync());
        }

        @Test
        @DisplayName("Should format toString with health status")
        void shouldFormatToStringWithHealthStatus() {
            NodeRegistry.NodeInfo node = new NodeRegistry.NodeInfo("Slave1", "localhost", 8080);
            node.setHealthy(true);
            node.setInSync(true);
            
            String str = node.toString();
            
            assertTrue(str.contains("Slave1"));
            assertTrue(str.contains("localhost"));
            assertTrue(str.contains("8080"));
            assertTrue(str.contains("HEALTHY"));
        }

        @Test
        @DisplayName("Should show OUT_OF_SYNC status in toString")
        void shouldShowOutOfSyncStatus() {
            NodeRegistry.NodeInfo node = new NodeRegistry.NodeInfo("Slave1", "localhost", 8080);
            node.setHealthy(true);
            node.setInSync(false);
            
            String str = node.toString();
            
            assertTrue(str.contains("OUT_OF_SYNC"));
        }

        @Test
        @DisplayName("Should show UNHEALTHY status in toString")
        void shouldShowUnhealthyStatus() {
            NodeRegistry.NodeInfo node = new NodeRegistry.NodeInfo("Slave1", "localhost", 8080);
            node.setHealthy(false);
            
            String str = node.toString();
            
            assertTrue(str.contains("UNHEALTHY"));
        }
    }

    @Nested
    @DisplayName("Node Selection Tests")
    class NodeSelectionTests {

        @Test
        @DisplayName("Should return null when no nodes available")
        void shouldReturnNullWhenNoNodesAvailable() {
            NodeRegistry.NodeInfo node = nodeRegistry.getFirstAvailableNode();
            
            assertNull(node);
        }

        @Test
        @DisplayName("Should return null when all nodes unhealthy")
        void shouldReturnNullWhenAllNodesUnhealthy() {
            // getFirstAvailableNode actually performs health check against real server
            // In unit tests without running server, all nodes will be unhealthy
            nodeRegistry.registerNode("Slave1", "localhost", 59999); // Non-existent port
            
            NodeRegistry.NodeInfo availableNode = nodeRegistry.getFirstAvailableNode();
            
            // Without a running server, node will be marked unhealthy
            assertNull(availableNode);
        }
    }

    @Nested
    @DisplayName("Out of Sync Detection Tests")
    class OutOfSyncDetectionTests {

        @Test
        @DisplayName("Should return empty list when all nodes in sync")
        void shouldReturnEmptyListWhenAllNodesInSync() {
            nodeRegistry.registerNode("Slave1", "localhost", 8080);
            NodeRegistry.NodeInfo node = nodeRegistry.getNode("Slave1");
            node.setHealthy(true);
            node.setInSync(true);
            
            List<NodeRegistry.NodeInfo> outOfSync = nodeRegistry.getOutOfSyncNodes();
            
            assertTrue(outOfSync.isEmpty());
        }

        @Test
        @DisplayName("Should detect out of sync nodes")
        void shouldDetectOutOfSyncNodes() {
            nodeRegistry.registerNode("Slave1", "localhost", 8080);
            nodeRegistry.registerNode("Slave2", "localhost", 8081);
            
            NodeRegistry.NodeInfo node1 = nodeRegistry.getNode("Slave1");
            node1.setHealthy(true);
            node1.setInSync(true);
            
            NodeRegistry.NodeInfo node2 = nodeRegistry.getNode("Slave2");
            node2.setHealthy(true);
            node2.setInSync(false);
            
            List<NodeRegistry.NodeInfo> outOfSync = nodeRegistry.getOutOfSyncNodes();
            
            assertEquals(1, outOfSync.size());
            assertEquals("Slave2", outOfSync.get(0).getNodeId());
        }

        @Test
        @DisplayName("Should not include unhealthy nodes in out of sync list")
        void shouldNotIncludeUnhealthyNodesInOutOfSyncList() {
            nodeRegistry.registerNode("Slave1", "localhost", 8080);
            NodeRegistry.NodeInfo node = nodeRegistry.getNode("Slave1");
            node.setHealthy(false);
            node.setInSync(false);
            
            List<NodeRegistry.NodeInfo> outOfSync = nodeRegistry.getOutOfSyncNodes();
            
            assertTrue(outOfSync.isEmpty());
        }
    }

    @Nested
    @DisplayName("Sequence Tracking Tests")
    class SequenceTrackingTests {

        @Test
        @DisplayName("Should store and retrieve sequences")
        void shouldStoreAndRetrieveSequences() {
            NodeRegistry.NodeInfo node = new NodeRegistry.NodeInfo("Slave1", "localhost", 8080);
            
            java.util.Map<String, Long> sequences = new java.util.HashMap<>();
            sequences.put("db1.users", 100L);
            sequences.put("db1.products", 50L);
            
            node.setLastKnownSequences(sequences);
            
            java.util.Map<String, Long> retrieved = node.getLastKnownSequences();
            
            assertEquals(100L, retrieved.get("db1.users"));
            assertEquals(50L, retrieved.get("db1.products"));
        }

        @Test
        @DisplayName("Should handle null sequences gracefully")
        void shouldHandleNullSequencesGracefully() {
            NodeRegistry.NodeInfo node = new NodeRegistry.NodeInfo("Slave1", "localhost", 8080);
            
            node.setLastKnownSequences(null);
            
            assertNotNull(node.getLastKnownSequences());
            assertTrue(node.getLastKnownSequences().isEmpty());
        }
    }
}

