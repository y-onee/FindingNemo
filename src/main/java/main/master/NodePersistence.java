package main.master;

import java.io.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Handles persistent storage of slave node registrations.
 * Stores nodes in a human-readable format.
 * 
 * @author GDC Implementation
 * @version 1.0
 */
public class NodePersistence {
    
    private static final String NODES_FILE = "gdc_nodes.txt";
    
    /**
     * Represents a registered node.
     */
    public static class NodeConfig {
        private final String nodeId;
        private final String host;
        private final int port;
        
        public NodeConfig(String nodeId, String host, int port) {
            this.nodeId = nodeId;
            this.host = host;
            this.port = port;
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
        
        @Override
        public String toString() {
            return nodeId + " " + host + " " + port;
        }
    }
    
    /**
     * Loads registered nodes from file.
     */
    public static List<NodeConfig> loadNodes() {
        List<NodeConfig> nodes = new ArrayList<>();
        File file = new File(NODES_FILE);
        
        if (!file.exists()) {
            return nodes;
        }
        
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                
                String[] parts = line.split("\\s+");
                if (parts.length >= 3) {
                    try {
                        String nodeId = parts[0];
                        String host = parts[1];
                        int port = Integer.parseInt(parts[2]);
                        nodes.add(new NodeConfig(nodeId, host, port));
                    } catch (NumberFormatException e) {
                        System.err.println("Warning: Invalid port in node config: " + line);
                    }
                }
            }
        } catch (IOException e) {
            System.err.println("Warning: Could not load node configuration: " + e.getMessage());
        }
        
        return nodes;
    }
    
    /**
     * Saves registered nodes to file.
     */
    public static void saveNodes(List<NodeConfig> nodes) {
        File file = new File(NODES_FILE);
        
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(file))) {
            writer.write("# Master Node - Slave Registry");
            writer.newLine();
            writer.write("# Format: nodeId host port");
            writer.newLine();
            writer.write("# Example: Slave1 192.168.1.102 8080");
            writer.newLine();
            writer.newLine();
            
            for (NodeConfig node : nodes) {
                writer.write(node.toString());
                writer.newLine();
            }
        } catch (IOException e) {
            System.err.println("Error: Could not save node configuration: " + e.getMessage());
        }
    }
    
    /**
     * Adds a new node to the configuration file.
     */
    public static void addNode(String nodeId, String host, int port) {
        List<NodeConfig> nodes = loadNodes();
        
        boolean exists = nodes.stream()
            .anyMatch(n -> n.getNodeId().equals(nodeId));
        
        if (exists) {
            nodes.removeIf(n -> n.getNodeId().equals(nodeId));
        }
        
        nodes.add(new NodeConfig(nodeId, host, port));
        saveNodes(nodes);
    }
    
    /**
     * Removes a node from the configuration file.
     */
    public static void removeNode(String nodeId) {
        List<NodeConfig> nodes = loadNodes();
        nodes.removeIf(n -> n.getNodeId().equals(nodeId));
        saveNodes(nodes);
    }
}

