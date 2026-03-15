package main.master;

import java.io.*;
import java.util.*;

/**
 * Handles persistent storage of replication metadata.
 * Stores replication configuration in a human-readable YAML-like format.
 * 
 * @author GDC Implementation
 * @version 1.0
 */
public class ReplicationPersistence {
    
    private static final String REPLICATION_FILE = "gdc_replication.yaml";
    
    /**
     * Loads replication metadata from file.
     */
    public static Map<String, List<String>> loadReplication() {
        Map<String, List<String>> replication = new HashMap<>();
        File file = new File(REPLICATION_FILE);
        
        if (!file.exists()) {
            return replication;
        }
        
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String line;
            String currentTable = null;
            
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                
                if (line.endsWith(":")) {
                    currentTable = line.substring(0, line.length() - 1).trim();
                    replication.putIfAbsent(currentTable, new ArrayList<>());
                }
                else if (currentTable != null && line.startsWith("-")) {
                    String nodeId = line.substring(1).trim();
                    replication.get(currentTable).add(nodeId);
                }
                else if (currentTable != null && line.startsWith("replicas:")) {
                    String replicasPart = line.substring(line.indexOf(":") + 1).trim();
                    if (replicasPart.startsWith("[")) {
                        replicasPart = replicasPart.substring(1, replicasPart.length() - 1);
                        String[] nodeIds = replicasPart.split(",");
                        for (String nodeId : nodeIds) {
                            replication.get(currentTable).add(nodeId.trim());
                        }
                    }
                }
            }
        } catch (IOException e) {
            System.err.println("Warning: Could not load replication configuration: " + e.getMessage());
        }
        
        return replication;
    }
    
    /**
     * Saves replication metadata to file.
     */
    public static void saveReplication(Map<String, List<String>> replication) {
        File file = new File(REPLICATION_FILE);
        
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(file))) {
            writer.write("# GDC Replication Configuration");
            writer.newLine();
            writer.write("# Format: database.table: [replica nodes]");
            writer.newLine();
            writer.write("# Example: db1.users: [Node1, Node2, Node3]");
            writer.newLine();
            writer.newLine();
            
            for (Map.Entry<String, List<String>> entry : replication.entrySet()) {
                writer.write(entry.getKey() + ":");
                writer.newLine();
                writer.write("  replicas: [");
                
                List<String> replicas = entry.getValue();
                for (int i = 0; i < replicas.size(); i++) {
                    writer.write(replicas.get(i));
                    if (i < replicas.size() - 1) {
                        writer.write(", ");
                    }
                }
                writer.write("]");
                writer.newLine();
                writer.newLine();
            }
        } catch (IOException e) {
            System.err.println("Error: Could not save replication configuration: " + e.getMessage());
        }
    }
    
    /**
     * Adds a replica for a table.
     */
    public static void addReplica(String databaseName, String tableName, String nodeId) {
        Map<String, List<String>> replication = loadReplication();
        String key = databaseName + "." + tableName;
        
        replication.putIfAbsent(key, new ArrayList<>());
        List<String> replicas = replication.get(key);
        
        if (!replicas.contains(nodeId)) {
            replicas.add(nodeId);
            saveReplication(replication);
        }
    }
    
    /**
     * Removes a replica for a table.
     */
    public static void removeReplica(String databaseName, String tableName, String nodeId) {
        Map<String, List<String>> replication = loadReplication();
        String key = databaseName + "." + tableName;
        
        List<String> replicas = replication.get(key);
        if (replicas != null) {
            replicas.remove(nodeId);
            if (replicas.isEmpty()) {
                replication.remove(key);
            }
            saveReplication(replication);
        }
    }
    
    /**
     * Gets all replicas for a table.
     */
    public static List<String> getReplicas(String databaseName, String tableName) {
        Map<String, List<String>> replication = loadReplication();
        String key = databaseName + "." + tableName;
        return replication.getOrDefault(key, new ArrayList<>());
    }
    
    /**
     * Loads the list of table names that should be automatically replicated to all nodes.
     */
    public static Set<String> loadAutoReplicateTables() {
        Set<String> autoReplicateTables = new HashSet<>();
        File file = new File(REPLICATION_FILE);
        
        if (!file.exists()) {
            return autoReplicateTables;
        }
        
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String line;
            boolean inAutoReplicateSection = false;
            
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                
                if (line.equals("_auto_replicate_tables:")) {
                    inAutoReplicateSection = true;
                    continue;
                }
                
                if (inAutoReplicateSection) {
                    if (line.endsWith(":") && !line.startsWith("-")) {
                        break;
                    }
                    
                    if (line.startsWith("-")) {
                        String tableName = line.substring(1).trim();
                        if (!tableName.isEmpty()) {
                            autoReplicateTables.add(tableName);
                        }
                    }
                }
            }
        } catch (IOException e) {
            System.err.println("Warning: Could not load auto-replicate table configuration: " + e.getMessage());
        }
        
        return autoReplicateTables;
    }
    
    /**
     * Checks if a table name should be automatically replicated to all nodes.
     */
    public static boolean shouldAutoReplicate(String tableName) {
        Set<String> autoReplicateTables = loadAutoReplicateTables();
        return autoReplicateTables.contains(tableName);
    }
    
    /**
     * Adds a node to all existing replicated tables.
     * Called when a new slave node is registered.
     * @return List of table keys (db.table) the node was added to
     */
    public static List<String> addNodeToAllReplicatedTables(String nodeId) {
        List<String> addedTo = new ArrayList<>();
        Map<String, List<String>> replication = loadReplication();
        
        for (Map.Entry<String, List<String>> entry : replication.entrySet()) {
            String tableKey = entry.getKey();
            
            // Skip the _auto_replicate_tables section
            if (tableKey.startsWith("_")) {
                continue;
            }
            
            List<String> replicas = entry.getValue();
            if (!replicas.contains(nodeId)) {
                replicas.add(nodeId);
                addedTo.add(tableKey);
            }
        }
        
        if (!addedTo.isEmpty()) {
            saveReplication(replication);
        }
        
        return addedTo;
    }
    
    /**
     * Gets all replicated table keys (db.table format).
     */
    public static Set<String> getAllReplicatedTables() {
        Set<String> tables = new HashSet<>();
        Map<String, List<String>> replication = loadReplication();
        
        for (String key : replication.keySet()) {
            if (!key.startsWith("_")) {
                tables.add(key);
            }
        }
        
        return tables;
    }
    
    /**
     * Adds a table to the auto-replicate list.
     */
    public static void addAutoReplicateTable(String tableName) {
        File file = new File(REPLICATION_FILE);
        Set<String> existing = loadAutoReplicateTables();
        
        if (existing.contains(tableName)) {
            return; // Already in list
        }
        
        try {
            // Read existing content
            StringBuilder content = new StringBuilder();
            boolean hasAutoSection = false;
            
            if (file.exists()) {
                try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        content.append(line).append("\n");
                        if (line.trim().equals("_auto_replicate_tables:")) {
                            hasAutoSection = true;
                        }
                    }
                }
            }
            
            // Add auto-replicate section if not present
            try (BufferedWriter writer = new BufferedWriter(new FileWriter(file))) {
                if (!hasAutoSection) {
                    if (content.length() == 0) {
                        writer.write("# GDC Replication Configuration\n");
                        writer.write("# Format: database.table: [replica nodes]\n\n");
                    } else {
                        writer.write(content.toString());
                    }
                    writer.write("_auto_replicate_tables:\n");
                    writer.write("  - " + tableName + "\n");
                } else {
                    // Insert table into existing section
                    String[] lines = content.toString().split("\n");
                    boolean inserted = false;
                    for (String line : lines) {
                        writer.write(line + "\n");
                        if (line.trim().equals("_auto_replicate_tables:") && !inserted) {
                            writer.write("  - " + tableName + "\n");
                            inserted = true;
                        }
                    }
                }
            }
            
            System.out.println("Added '" + tableName + "' to auto-replicate tables");
            
        } catch (IOException e) {
            System.err.println("Error: Could not add auto-replicate table: " + e.getMessage());
        }
    }
}

