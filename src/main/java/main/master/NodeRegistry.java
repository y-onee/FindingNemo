package main.master;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import main.shared.network.HttpClientWrapper;

/**
 * Manages slave node connection information and health status.
 * Maintains a registry of available slave nodes with their host/port and health status.
 * 
 * @author GDC Implementation
 * @version 1.0
 */
public class NodeRegistry {
    
    /**
     * Represents a slave node with connection info and health status.
     */
    public static class NodeInfo {
        private final String nodeId;
        private final String host;
        private final int port;
        private boolean healthy;       // Can reach the node
        private boolean inSync;        // Sequences match master's WAL
        private long lastHealthCheck;
        private Map<String, Long> lastKnownSequences;  // Slave's last reported sequences
        
        public NodeInfo(String nodeId, String host, int port) {
            this.nodeId = nodeId;
            this.host = host;
            this.port = port;
            this.healthy = false;
            this.inSync = true;  // Assume in sync until proven otherwise
            this.lastHealthCheck = 0;
            this.lastKnownSequences = new HashMap<>();
        }
        
        public String getNodeId() {
            return nodeId;
        }
        
        public String getHost() {
            return host;
        }
        
        public int getPort() {
            return port;
        }
        
        public boolean isHealthy() {
            return healthy;
        }
        
        public void setHealthy(boolean healthy) {
            this.healthy = healthy;
            this.lastHealthCheck = System.currentTimeMillis();
        }
        
        public boolean isInSync() {
            return inSync;
        }
        
        public void setInSync(boolean inSync) {
            this.inSync = inSync;
        }
        
        public Map<String, Long> getLastKnownSequences() {
            return lastKnownSequences;
        }
        
        public void setLastKnownSequences(Map<String, Long> sequences) {
            this.lastKnownSequences = sequences != null ? sequences : new HashMap<>();
        }
        
        public long getLastHealthCheck() {
            return lastHealthCheck;
        }
        
        public String getBaseUrl() {
            return "http://" + host + ":" + port;
        }
        
        @Override
        public String toString() {
            String status = healthy ? (inSync ? "HEALTHY" : "OUT_OF_SYNC") : "UNHEALTHY";
            return String.format("Slave[%s] %s:%d [%s]", nodeId, host, port, status);
        }
    }
    
    private final Map<String, NodeInfo> nodes = new ConcurrentHashMap<>();
    
    /**
     * Registers a slave node.
     */
    public void registerNode(String nodeId, String host, int port) {
        NodeInfo node = new NodeInfo(nodeId, host, port);
        nodes.put(nodeId, node);
        System.out.println("Registered slave node: " + node);
    }
    
    /**
     * Removes a slave node from the registry.
     */
    public void unregisterNode(String nodeId) {
        NodeInfo removed = nodes.remove(nodeId);
        if (removed != null) {
            System.out.println("Unregistered slave node: " + removed);
        }
    }
    
    /**
     * Gets a node by its ID.
     */
    public NodeInfo getNode(String nodeId) {
        return nodes.get(nodeId);
    }
    
    /**
     * Gets the first available healthy node.
     * Iterates through all nodes and returns the first healthy one.
     */
    public NodeInfo getFirstAvailableNode() {
        if (nodes.isEmpty()) {
            return null;
        }
        
        for (NodeInfo node : nodes.values()) {
            checkNodeHealth(node);
            if (node.isHealthy()) {
                return node;
            }
        }
        
        return null;  // No healthy nodes found
    }
    
    /**
     * Checks the health of a specific node (simple ping).
     */
    public boolean checkNodeHealth(NodeInfo node) {
        try {
            HttpClientWrapper client = new HttpClientWrapper(node.getBaseUrl());
            boolean isHealthy = client.checkHealth();
            node.setHealthy(isHealthy);
            return isHealthy;
        } catch (Exception e) {
            node.setHealthy(false);
            return false;
        }
    }
    
    /**
     * Checks health with sequence comparison.
     * @param masterSequences Map of db.table -> master's WAL sequence
     * @return true if node is healthy AND in sync
     */
    public boolean checkNodeHealthWithSequences(NodeInfo node,
                                                Map<String, Long> masterSequences,
                                                java.util.function.Predicate<String> keyFilter) {
        try {
            HttpClientWrapper client = new HttpClientWrapper(node.getBaseUrl());
            Map<String, Long> slaveSequences = client.checkHealthWithSequences();
            
            if (slaveSequences == null) {
                node.setHealthy(false);
                node.setInSync(false);
                return false;
            }
            
            node.setHealthy(true);
            node.setLastKnownSequences(slaveSequences);
            
            // Compare sequences - slave must have same or higher for relevant tables/fragments
            boolean inSync = true;
            for (Map.Entry<String, Long> entry : masterSequences.entrySet()) {
                if (keyFilter != null && !keyFilter.test(entry.getKey())) {
                    continue; // skip keys not owned by this node
                }
                long masterSeq = entry.getValue();
                long slaveSeq = slaveSequences.getOrDefault(entry.getKey(), 0L);
                
                if (slaveSeq < masterSeq) {
                    inSync = false;
                    break;
                }
            }
            
            node.setInSync(inSync);
            return inSync;
            
        } catch (Exception e) {
            node.setHealthy(false);
            node.setInSync(false);
            return false;
        }
    }
    
    /**
     * Checks health of all registered nodes.
     */
    public void checkAllNodesHealth() {
        for (NodeInfo node : nodes.values()) {
            checkNodeHealth(node);
        }
    }
    
    /**
     * Checks health of all nodes with sequence comparison.
     */
    public void checkAllNodesHealthWithSequences(Map<String, Long> masterSequences,
                                                 java.util.function.Predicate<String> keyFilter) {
        for (NodeInfo node : nodes.values()) {
            checkNodeHealthWithSequences(node, masterSequences, keyFilter);
        }
    }
    
    /**
     * Gets list of out-of-sync nodes.
     */
    public List<NodeInfo> getOutOfSyncNodes() {
        List<NodeInfo> outOfSync = new ArrayList<>();
        for (NodeInfo node : nodes.values()) {
            if (node.isHealthy() && !node.isInSync()) {
                outOfSync.add(node);
            }
        }
        return outOfSync;
    }
    
    /**
     * Lists all registered nodes with their status.
     */
    public List<String> listNodes() {
        List<String> nodeList = new ArrayList<>();
        for (NodeInfo node : nodes.values()) {
            nodeList.add(node.toString());
        }
        return nodeList;
    }
    
    /**
     * Gets all registered nodes.
     */
    public Collection<NodeInfo> getAllNodes() {
        return nodes.values();
    }
    
    /**
     * Checks if any nodes are registered.
     */
    public boolean hasNodes() {
        return !nodes.isEmpty();
    }
}

