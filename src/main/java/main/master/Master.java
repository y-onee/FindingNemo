package main.master;

import com.sun.net.httpserver.HttpServer;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Scanner;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import main.shared.auth.Authenticator;
import main.shared.auth.Authentication;
import main.shared.auth.Logging;
import main.shared.transaction.UserSessionManager;
import main.shared.transaction.LockManager;
import main.shared.network.HttpClientWrapper;
import main.master.handlers.MasterExecuteHandler;

/**
 * Master Node (GDC) - Front door for clients.
 * Handles user authentication, SQL command parsing, and forwards operations to slave nodes.
 * Maintains catalog of databases/tables and node registry.
 * 
 * @author GDC Implementation
 * @version 2.0 - Refactored to Master/Slave architecture
 */
public class Master {
    
    private final NodeRegistry nodeRegistry;
    private final CatalogManager catalogManager;
    private final DatabaseManager databaseManager;  // NEW: handles database-level ops on Master
    private final WriteAheadLog wal;  // WAL for durability
    private final Authenticator auth;
    private final Map<String, AtomicLong> verticalIdCounters = new ConcurrentHashMap<>();
    private final Map<String, AtomicLong> horizontalIdCounters = new ConcurrentHashMap<>();
    private final MasterBackupManager backupManager;
    private final ShardHealthService shardHealthService;
    private HttpServer httpServer;
    private static final int DEFAULT_API_PORT = 9000;
    
    /**
     * Creates a Master with default slave node (localhost:8080).
     */
    public Master() {
        this("localhost", 8080);
    }
    
    /**
     * Creates a Master with specified slave node.
     */
    public Master(String nodeHost, int nodePort) {
        this.nodeRegistry = new NodeRegistry();
        this.catalogManager = new CatalogManager();
        this.databaseManager = new DatabaseManager();  // NEW: Master owns databases
        this.wal = new WriteAheadLog();  // Initialize WAL
        this.auth = new Authentication();
        this.backupManager = new MasterBackupManager();
        this.shardHealthService = new ShardHealthService();
        BannerPrinter.print();
        
        loadPersistentNodes();
        
        if (!nodeRegistry.hasNodes()) {
            nodeRegistry.registerNode("Slave1", nodeHost, nodePort);
            System.out.println("Registered primary slave node: Slave1 at " + nodeHost + ":" + nodePort);
        } else {
            System.out.println("Loaded " + nodeRegistry.getAllNodes().size() + " slave node(s) from configuration");
        }
        
        loadReplicationMetadata();
        nodeRegistry.checkAllNodesHealth();
        startHttpServer();
    }
    
    /**
     * Main entry point for Master node.
     */
    public static void main(String[] args) throws IOException {
        String host = "localhost";
        int port = 8080;
        
        if (args.length >= 1) {
            host = args[0];
        }
        if (args.length >= 2) {
            try {
                port = Integer.parseInt(args[1]);
            } catch (NumberFormatException e) {
                System.err.println("Invalid port number: " + args[1]);
                System.err.println("Using default port: " + port);
            }
        }
        
        System.out.println("=== MASTER NODE (GDC) ===");
        System.out.println("Connecting to slave node at " + host + ":" + port);
        
        Master master = new Master(host, port);
        master.start();
    }
    
    /**
     * Starts the Master with client terminal interface.
     */
    public void start() throws IOException {
        Scanner sc = new Scanner(System.in);
        
        while (true) {
            System.out.println("\n=== Master Node (Global Data Coordinator) ===");
            System.out.println("1. Log in");
            System.out.println("2. Sign Up");
            System.out.println("3. Forgot Password?");
            System.out.println("4. Show Slave Node Status");
            System.out.println("5. Register Slave Node");
            System.out.println("6. Copy/Backup Master");
            System.out.println("7. Exit");
            System.out.print("Choose an option: ");
            
            int userChoice = sc.nextInt();
            sc.nextLine();
            
            switch (userChoice) {
                case 1:
                    handleLogin(sc);
                    break;
                case 2:
                    handleSignUp(sc);
                    break;
                case 3:
                    handleForgot(sc);
                    break;
                case 4:
                    showNodeStatus();
                    break;
                case 5:
                    handleRegisterNode(sc);
                    break;
                case 6:
                    backupManager.copyMasterInteractive(sc);
                    break;
                case 7:
                    System.out.println("Goodbye!");
                    sc.close();
                    return;
                default:
                    System.out.println("Invalid choice! Please try again.");
            }
        }
    }
    
    private void handleLogin(Scanner sc) throws IOException {
        System.out.print("Enter your Username: ");
        String username = sc.nextLine();
        System.out.print("Enter your Password: ");
        String password = sc.nextLine();
        
        boolean success = auth.userLogin(username, password);
        if (success) {
            Logging.auditRecord(username, "login_success");
            System.out.println("Welcome to the DBMS Terminal.\nPress q to exit\nPress h for help");
            dbTerminal(sc, username);
        } else {
            Logging.auditRecord(username, "login_failure");
        }
    }
    
    private void handleSignUp(Scanner sc) {
        System.out.print("Enter your Username: ");
        String newUser = sc.nextLine();
        System.out.print("Enter your Password: ");
        String newPassword = sc.nextLine();
        System.out.print("Enter Security Question: ");
        String securityQuestion = sc.nextLine();
        System.out.print("Enter Security Answer: ");
        String securityAnswer = sc.nextLine();
        
        auth.registerUser(newUser, newPassword, securityQuestion, securityAnswer);
    }
    
    private void handleForgot(Scanner sc) {
        System.out.print("Password Recovery");
        try {
            auth.passwordRecovery();
        } catch (FileNotFoundException e) {
            System.out.println("Error: User data file not found.");
        }
    }
    
    private void showNodeStatus() {
        System.out.println();
        System.out.println("\n=== Slave Node Status ===");
        if (!nodeRegistry.hasNodes()) {
            System.out.println("No slave nodes registered.");
            System.out.println("----------------------------------------");
            return;
        }
        
        // Get master's WAL sequences for comparison
        Map<String, Long> masterSequences = getAllWalSequences();
        nodeRegistry.checkAllNodesHealthWithSequences(masterSequences, key -> true);
        
        for (String nodeInfo : nodeRegistry.listNodes()) {
            System.out.println("  " + nodeInfo);
        }
        
        // Show out-of-sync nodes
        List<NodeRegistry.NodeInfo> outOfSync = nodeRegistry.getOutOfSyncNodes();
        if (!outOfSync.isEmpty()) {
            System.out.println("\n  Out-of-sync nodes need recovery. Use 'SYNC NODE <nodeId>' to recover.");
        }
        System.out.println("----------------------------------------");
        System.out.println();
    }
    
    /**
     * Gets all WAL sequences from master (for all known tables).
     */
    private Map<String, Long> getAllWalSequences() {
        Map<String, Long> sequences = new HashMap<>();
        
        // Get sequences for all tables in all databases
        for (String dbName : databaseManager.getAllDatabases()) {
            for (String table : databaseManager.getTables(dbName)) {
                List<String> walFragments = catalogManager.getWalFragments(dbName, table);
                for (String fragmentTable : walFragments) {
                    long seq = wal.getCurrentSequence(dbName, fragmentTable);
                    if (seq > 0) {
                        sequences.put(dbName + "." + fragmentTable, seq);
                    }
                }
            }
        }
        
        return sequences;
    }
    
    private void handleRegisterNode(Scanner sc) {
        System.out.println("\n=== Register Slave Node ===");
        System.out.println("Enter node information in format: <nodeId> <host> <port>");
        System.out.println("Example: Slave2 192.168.1.102 8080");
        System.out.print("Input: ");
        
        String input = sc.nextLine().trim();
        String[] parts = input.split("\\s+");
        
        if (parts.length < 3) {
            System.out.println("Error: Invalid format. Use: <nodeId> <host> <port>");
            return;
        }
        
        String nodeId = parts[0];
        String host = parts[1];
        int port;
        
        try {
            port = Integer.parseInt(parts[2]);
        } catch (NumberFormatException e) {
            System.out.println("Error: Invalid port number: " + parts[2]);
            return;
        }
        
        registerSlaveNode(nodeId, host, port);
        NodePersistence.addNode(nodeId, host, port);
        
        System.out.println("Successfully registered slave node: " + nodeId + " at " + host + ":" + port);
        
        // Add new node to all replicated tables
        List<String> addedTables = ReplicationPersistence.addNodeToAllReplicatedTables(nodeId);
        if (!addedTables.isEmpty()) {
            System.out.println("Added " + nodeId + " to " + addedTables.size() + " replicated table(s):");
            for (String table : addedTables) {
                System.out.println("  - " + table);
            }
            
            // Also register in catalog manager
            for (String tableKey : addedTables) {
                String[] keyParts = tableKey.split("\\.", 2);
                if (keyParts.length == 2) {
                    catalogManager.registerReplica(keyParts[0], keyParts[1], nodeId);
                }
            }
            
            // Prompt for sync
            System.out.print("\nSync WAL to new node now? (y/n): ");
            String choice = sc.nextLine().trim().toLowerCase();
            if (choice.equals("y") || choice.equals("yes")) {
                System.out.println(syncNodeWithWal(nodeId));
            } else {
                System.out.println("Skipped sync. Use 'SYNC NODE " + nodeId + "' later to sync.");
            }
        } else {
            System.out.println("No replicated tables to add this node to.");
        }
    }
    
    /**
     * Syncs a node with WAL entries for all replicated tables.
     */
    private String syncNodeWithWal(String nodeId) {
        NodeRegistry.NodeInfo node = nodeRegistry.getNode(nodeId);
        if (node == null) {
            return "ERROR: Node not found";
        }
        
        // Check node health first
        nodeRegistry.checkNodeHealth(node);
        if (!node.isHealthy()) {
            return "ERROR: Node is unreachable. Cannot sync.";
        }
        
        StringBuilder result = new StringBuilder();
        result.append("=== Syncing Node: ").append(nodeId).append(" ===\n");
        
        int totalSynced = 0;
        int totalFailed = 0;
        
        // Get all replicated tables this node should have
        Map<String, Long> masterSequences = getAllWalSequences();
        
        for (Map.Entry<String, Long> entry : masterSequences.entrySet()) {
            String tableKey = entry.getKey();
            String[] keyParts = tableKey.split("\\.", 2);
            if (keyParts.length != 2) continue;
            
            String database = keyParts[0];
            String table = keyParts[1];
            
            // Get all committed WAL entries for this table
            List<WriteAheadLog.WalEntry> allEntries = wal.getAllEntries(database, table);
            List<HttpClientWrapper.WalSyncEntry> toSync = new ArrayList<>();
            
            for (WriteAheadLog.WalEntry walEntry : allEntries) {
                if (walEntry.status.equals("C")) {
                    toSync.add(new HttpClientWrapper.WalSyncEntry(walEntry.sequenceNumber, walEntry.sql));
                }
            }
            
            if (toSync.isEmpty()) {
                continue;
            }
            
            result.append("  ").append(tableKey).append(": sending ").append(toSync.size()).append(" entries... ");
            
            try {
                HttpClientWrapper client = new HttpClientWrapper(node.getBaseUrl());
                String syncResult = client.syncWalEntries(database, table, toSync);
                
                if (syncResult.contains("\"status\":\"ok\"") || syncResult.contains("\"status\":\"partial\"")) {
                    result.append("OK\n");
                    totalSynced += toSync.size();
                } else {
                    result.append("FAILED\n");
                    totalFailed += toSync.size();
                }
            } catch (IOException e) {
                result.append("ERROR: ").append(e.getMessage()).append("\n");
                totalFailed += toSync.size();
            }
        }
        
        result.append("\nSync complete: ").append(totalSynced).append(" synced, ").append(totalFailed).append(" failed");
        return result.toString();
    }
    
    private void loadPersistentNodes() {
        List<NodePersistence.NodeConfig> nodes = NodePersistence.loadNodes();
        
        for (NodePersistence.NodeConfig config : nodes) {
            nodeRegistry.registerNode(config.getNodeId(), config.getHost(), config.getPort());
            System.out.println("Loaded slave node: " + config.getNodeId() + " at " + config.getHost() + ":" + config.getPort());
        }
    }
    
    private void loadReplicationMetadata() {
        Map<String, List<String>> replication = ReplicationPersistence.loadReplication();
        
        for (Map.Entry<String, List<String>> entry : replication.entrySet()) {
            String[] parts = entry.getKey().split("\\.");
            if (parts.length == 2) {
                String databaseName = parts[0];
                String tableName = parts[1];
                
                for (String nodeId : entry.getValue()) {
                    catalogManager.registerReplica(databaseName, tableName, nodeId);
                }
                
                System.out.println("Loaded replication config: " + entry.getKey() + " -> " + entry.getValue());
            }
        }
    }
    
    private void dbTerminal(Scanner sc, String loggedInUser) throws IOException {
        UserSessionManager.setCurrentActiveUser(loggedInUser);
        
        while (true) {
            String currentActiveUser = UserSessionManager.getCurrentActiveUser();
            String userPrompt = currentActiveUser != null ? "[" + currentActiveUser + "]" : "";
            System.out.print(userPrompt + " Master> ");
            
            String input = sc.nextLine().trim();
            
            if (input.equals("q")) {
                System.out.println("Exiting Terminal...");
                if (currentActiveUser != null) {
                    LockManager.releaseAllLocks(currentActiveUser);
                }
                break;
            }
            
            else if (input.equals("h")) {
                showHelp();
            }
            
            else {
                String result = routeQuery(input, currentActiveUser);
                System.out.println(result);
            }
        }
    }
    
    /**
     * Public method to execute SQL commands (used by HTTP API).
     */
    public String executeSQL(String sqlCommand, String username) {
        return routeQuery(sqlCommand, username);
    }
    
    private String routeQuery(String sqlCommand, String username) {
        String upperCommand = sqlCommand.toUpperCase().trim();
        
        // ===== DATABASE OPERATIONS - handled locally on Master =====
        if (upperCommand.equals("SHOW DATABASES") || upperCommand.equals("SHOW DBS")) {
            return databaseManager.showDatabases();
        }
        
        if (upperCommand.startsWith("CREATE DATABASE") || upperCommand.startsWith("CREATE DB")) {
            String[] parts = sqlCommand.split("\\s+", 3);
            if (parts.length < 3) {
                return "Syntax error: CREATE DATABASE/DB requires database name";
            }
            return databaseManager.createDatabase(parts[2].trim());
        }
        
        if (upperCommand.startsWith("DELETE DATABASE") || upperCommand.startsWith("DELETE DB")) {
            String[] parts = sqlCommand.split("\\s+", 3);
            if (parts.length < 3) {
                return "Syntax error: DELETE DATABASE/DB requires database name";
            }
            String dbName = parts[2].trim();
            // Also notify slaves to clean up table data for this database
            broadcastDatabaseDelete(dbName);
            return databaseManager.deleteDatabase(dbName);
        }
        
        if (upperCommand.startsWith("USE DATABASE") || upperCommand.startsWith("USE DB")) {
            String[] parts = sqlCommand.split("\\s+", 3);
            if (parts.length < 3) {
                return "Syntax error: USE DATABASE/DB requires database name";
            }
            return databaseManager.useDatabase(parts[2].trim());
        }
        
        // ===== SHOW WAL - admin command =====
        if (upperCommand.startsWith("SHOW WAL")) {
            return handleShowWal(sqlCommand);
        }
        
        // ===== SHOW SYNC - show node sync status =====
        if (upperCommand.equals("SHOW SYNC")) {
            return handleShowSync();
        }
        
        // ===== SYNC NODE - recover out-of-sync node =====
        if (upperCommand.startsWith("SYNC NODE")) {
            return handleSyncNode(sqlCommand);
        }

        // ===== COPY MASTER - backup GCD to another host =====
        if (upperCommand.startsWith("COPY MASTER")) {
            return backupManager.copyMaster(sqlCommand);
        }

        // ===== INFO <table> =====
        if (upperCommand.startsWith("INFO ")) {
            String[] parts = sqlCommand.split("\\s+", 2);
            if (parts.length < 2) {
                return "Syntax: INFO <tableName>";
            }
            String currentDb = databaseManager.getCurrentDatabase();
            if (currentDb == null) {
                return "No database selected. Use 'USE DATABASE <name>' first.";
            }
            return handleInfoTable(currentDb, parts[1].trim());
        }
        
        // ===== TABLE OPERATIONS - forward to Slaves =====
        String currentDb = databaseManager.getCurrentDatabase();
        
        // Check if database is selected for table operations
        if (isTableOperation(upperCommand)) {
            if (currentDb == null) {
                return "No Database selected. Please 'USE DATABASE' before proceeding";
            }
        }

        // SHOW TABLES handled on master to reflect sharded/fragmented metadata
        if (upperCommand.startsWith("SHOW TABLES")) {
            Set<String> tables = databaseManager.getTables(currentDb);
            if (tables.isEmpty()) {
                return "No tables found in database: " + currentDb;
            }
            StringBuilder sb = new StringBuilder();
            sb.append("Tables in database '").append(currentDb).append("':\n");
            for (String t : tables) {
                sb.append("  ").append(t).append("\n");
            }
            return sb.toString().trim();
        }
        
        // Handle sharded CREATE TABLE
        if (upperCommand.startsWith("CREATE TABLE") && upperCommand.contains("SHARD")) {
            if (currentDb == null) {
                return "No Database selected. Please 'USE DATABASE' before proceeding";
            }
            return handleShardedCreate(sqlCommand, currentDb);
        }

        String tableName = extractTableName(sqlCommand);
        CatalogManager.ShardMetadata shardMeta = null;
        if (currentDb != null && tableName != null) {
            shardMeta = catalogManager.getShardMetadata(currentDb, tableName);
        }

        if (shardMeta != null) {
            if (shardMeta.getType() == CatalogManager.ShardMetadata.ShardType.HORIZONTAL) {
                return handleHorizontalOperation(sqlCommand, upperCommand, currentDb, tableName, shardMeta);
            } else if (shardMeta.getType() == CatalogManager.ShardMetadata.ShardType.VERTICAL) {
                return handleVerticalOperation(sqlCommand, upperCommand, currentDb, tableName, shardMeta);
            }
        }

        List<String> replicaNodes = null;
        if (currentDb != null && tableName != null) {
            replicaNodes = catalogManager.getReplicasForTable(currentDb, tableName);
        }
        
        boolean isWrite = isWriteOperation(sqlCommand);
        
        // ===== WAL: Log BEFORE write operations =====
        long walSeq = -1;
        String walOperation = null;
        if (isWrite && currentDb != null && tableName != null) {
            walOperation = extractOperation(upperCommand);
            walSeq = wal.logBeforeWrite(currentDb, tableName, walOperation, sqlCommand);
        }
        
        // Prepend database context and sequence to command for slaves
        String commandWithContext = prependDatabaseContext(sqlCommand, currentDb);
        if (walSeq > 0 && currentDb != null && tableName != null) {
            // Add sequence prefix: __SEQ:db.table:N__ 
            commandWithContext = "__SEQ:" + currentDb + "." + tableName + ":" + walSeq + "__ " + commandWithContext;
        }
        
        String result;
        boolean success = false;
        
        if (isWrite && replicaNodes != null && replicaNodes.size() > 1) {
            result = broadcastToReplicas(commandWithContext, username, replicaNodes, currentDb, tableName);
            success = !result.startsWith("ERROR:");
        } else if (!isWrite && replicaNodes != null && replicaNodes.size() > 1) {
            result = routeToAnyReplica(commandWithContext, username, replicaNodes);
            success = true; // Reads don't need WAL tracking
        } else {
            // For CREATE TABLE with no explicit replicas, broadcast to all available nodes
            if (isWrite && upperCommand.startsWith("CREATE TABLE") && replicaNodes == null) {
                Collection<NodeRegistry.NodeInfo> allNodes = nodeRegistry.getAllNodes();
                if (allNodes.size() > 1) {
                    // Convert to list of node IDs and broadcast
                    List<String> allNodeIds = new ArrayList<>();
                    for (NodeRegistry.NodeInfo node : allNodes) {
                        allNodeIds.add(node.getNodeId());
                    }
                    result = broadcastToReplicas(commandWithContext, username, allNodeIds, currentDb, tableName);
                    success = !result.startsWith("ERROR:");
                } else {
                    // Single node, forward normally
                    String targetNode = null;
                    if (currentDb != null && tableName != null) {
                        targetNode = catalogManager.getNodeForTable(currentDb, tableName);
                    }
                    if (targetNode != null) {
                        result = forwardToSpecificNode(commandWithContext, targetNode);
                    } else {
                        result = forwardToSlaveNode(commandWithContext, username);
                    }
                    success = !result.startsWith("ERROR");
                }
            } else {
                // Prefer the node registered for this table, otherwise any healthy node.
                String targetNode = null;
                if (currentDb != null && tableName != null) {
                    targetNode = catalogManager.getNodeForTable(currentDb, tableName);
                }
                if (targetNode != null) {
                    result = forwardToSpecificNode(commandWithContext, targetNode);
                } else {
                    result = forwardToSlaveNode(commandWithContext, username);
                }
                success = !result.startsWith("ERROR");
            }
        }
        
        // ===== WAL: Mark committed or rolled back =====
        if (walSeq > 0 && currentDb != null && tableName != null) {
            if (success) {
                wal.markCommitted(currentDb, tableName, walSeq);
            } else {
                wal.markRolledBack(currentDb, tableName, walSeq);
            }
        }
        
        return result;
    }
    
    /**
     * Extracts operation type from SQL command.
     */
    private String extractOperation(String upperCommand) {
        if (upperCommand.startsWith("INSERT")) return "INSERT";
        if (upperCommand.startsWith("UPDATE")) return "UPDATE";
        if (upperCommand.startsWith("DELETE FROM")) return "DELETE";
        if (upperCommand.startsWith("CREATE TABLE")) return "CREATE";
        if (upperCommand.startsWith("DROP TABLE")) return "DROP";
        if (upperCommand.startsWith("TRUNCATE")) return "TRUNCATE";
        return "UNKNOWN";
    }
    
    /**
     * Handles SHOW WAL command for debugging/admin.
     */
    private String handleShowWal(String sqlCommand) {
        String currentDb = databaseManager.getCurrentDatabase();
        if (currentDb == null) {
            return "No database selected. Use 'USE DATABASE <name>' first.";
        }
        
        String[] parts = sqlCommand.split("\\s+");
        if (parts.length < 3) {
            return "Syntax: SHOW WAL <tableName>";
        }
        
        String tableName = parts[2].trim();
        List<WriteAheadLog.WalEntry> entries = wal.getAllEntries(currentDb, tableName);
        
        if (entries.isEmpty()) {
            return "No WAL entries for " + currentDb + "." + tableName;
        }
        
        StringBuilder sb = new StringBuilder();
        sb.append("=== WAL for ").append(currentDb).append(".").append(tableName).append(" ===\n");
        sb.append("SEQ\tSTATUS\tOPERATION\tSQL\n");
        sb.append("---\t------\t---------\t---\n");
        
        for (WriteAheadLog.WalEntry entry : entries) {
            String statusLabel = entry.status.equals("C") ? "COMMIT" : 
                                 entry.status.equals("P") ? "PENDING" : "ROLLBACK";
            sb.append(entry.sequenceNumber).append("\t")
              .append(statusLabel).append("\t")
              .append(entry.operation).append("\t")
              .append(entry.sql).append("\n");
        }
        
        return sb.toString();
    }
    
    /**
     * Handles SHOW SYNC command - displays sync status of all nodes.
     */
    private String handleShowSync() {
        Map<String, Long> masterSequences = getAllWalSequences();
        nodeRegistry.checkAllNodesHealthWithSequences(masterSequences, key -> true);
        
        StringBuilder sb = new StringBuilder();
        sb.append("=== Node Sync Status ===\n");
        sb.append("NODE\t\tSTATUS\t\tBEHIND\n");
        sb.append("----\t\t------\t\t------\n");
        
        for (NodeRegistry.NodeInfo node : nodeRegistry.getAllNodes()) {
            sb.append(node.getNodeId()).append("\t\t");
            
            if (!node.isHealthy()) {
                sb.append("UNREACHABLE\t-\n");
                continue;
            }
            
            if (node.isInSync()) {
                sb.append("IN_SYNC\t\t0\n");
            } else {
                // Calculate how many entries behind
                int totalBehind = 0;
                Map<String, Long> slaveSeqs = node.getLastKnownSequences();
                for (Map.Entry<String, Long> entry : masterSequences.entrySet()) {
                    long masterSeq = entry.getValue();
                    long slaveSeq = slaveSeqs.getOrDefault(entry.getKey(), 0L);
                    if (slaveSeq < masterSeq) {
                        totalBehind += (masterSeq - slaveSeq);
                    }
                }
                sb.append("OUT_OF_SYNC\t").append(totalBehind).append(" entries\n");
            }
        }
        
        sb.append("\nUse 'SYNC NODE <nodeId>' to recover out-of-sync nodes.");
        return sb.toString();
    }
    
    /**
     * Handles SYNC NODE command - sends WAL entries to recover a node.
     */
    private String handleSyncNode(String sqlCommand) {
        String[] parts = sqlCommand.split("\\s+");
        if (parts.length < 3) {
            return "Syntax: SYNC NODE <nodeId>";
        }
        
        String nodeId = parts[2].trim();
        NodeRegistry.NodeInfo node = nodeRegistry.getNode(nodeId);
        
        if (node == null) {
            return "ERROR: Node '" + nodeId + "' not found";
        }
        
        if (!node.isHealthy()) {
            return "ERROR: Node '" + nodeId + "' is unreachable. Cannot sync.";
        }
        
        // Get master sequences and slave sequences
        Map<String, Long> masterSequences = getAllWalSequences();
        Map<String, Long> slaveSequences = node.getLastKnownSequences();
        
        StringBuilder result = new StringBuilder();
        result.append("=== Syncing Node: ").append(nodeId).append(" ===\n");
        
        int totalSynced = 0;
        int totalFailed = 0;
        
        // For each table that needs sync
        for (Map.Entry<String, Long> entry : masterSequences.entrySet()) {
            String tableKey = entry.getKey();
            long masterSeq = entry.getValue();
            long slaveSeq = slaveSequences.getOrDefault(tableKey, 0L);

            // Skip fragments not owned by this node (horizontal: nodeId_value, vertical: nodeId)
            if (!nodeOwnsFragment(tableKey, nodeId)) {
                continue;
            }
            
            if (slaveSeq >= masterSeq) {
                continue; // Already in sync
            }
            
            String[] keyParts = tableKey.split("\\.", 2);
            if (keyParts.length != 2) continue;
            
            String database = keyParts[0];
            String table = keyParts[1];
            
            // Get WAL entries that slave is missing
            List<WriteAheadLog.WalEntry> allEntries = wal.getAllEntries(database, table);
            List<HttpClientWrapper.WalSyncEntry> toSync = new ArrayList<>();
            
            for (WriteAheadLog.WalEntry walEntry : allEntries) {
                if (walEntry.sequenceNumber > slaveSeq && walEntry.status.equals("C")) {
                    toSync.add(new HttpClientWrapper.WalSyncEntry(walEntry.sequenceNumber, walEntry.sql));
                }
            }
            
            if (toSync.isEmpty()) {
                continue;
            }
            
            result.append("  ").append(tableKey).append(": sending ").append(toSync.size()).append(" entries... ");
            
            try {
                HttpClientWrapper client = new HttpClientWrapper(node.getBaseUrl());
                String syncResult = client.syncWalEntries(database, table, toSync);
                
                if (syncResult.contains("\"status\":\"ok\"") || syncResult.contains("\"status\":\"partial\"")) {
                    result.append("OK\n");
                    totalSynced += toSync.size();
                } else {
                    result.append("FAILED\n");
                    totalFailed += toSync.size();
                }
            } catch (IOException e) {
                result.append("ERROR: ").append(e.getMessage()).append("\n");
                totalFailed += toSync.size();
            }
        }
        
        result.append("\nSync complete: ").append(totalSynced).append(" synced, ").append(totalFailed).append(" failed");
        
        // Refresh node status
        nodeRegistry.checkNodeHealthWithSequences(node, masterSequences, null);
        
        return result.toString();
    }

    /**
    * Determines if a WAL fragment key belongs to the given node.
    * Horizontal: fragment suffix starts with "<nodeId>_"
    * Vertical:   fragment suffix equals "<nodeId>"
    * Unsharded:  no fragment -> owned by caller.
    */
    private boolean nodeOwnsFragment(String tableKey, String nodeId) {
        int idx = tableKey.indexOf("__");
        if (idx < 0) {
            return true; // unsharded or legacy key
        }
        String fragment = tableKey.substring(idx + 2);
        if (fragment.startsWith(nodeId + "_")) {
            return true; // horizontal shard owned by node
        }
        return fragment.equals(nodeId); // vertical shard
    }

    /**
     * Displays metadata and per-node info for a table.
     */
    private String handleInfoTable(String database, String tableName) {
        StringBuilder sb = new StringBuilder();
        sb.append("=== TABLE INFO: ").append(database).append(".").append(tableName).append(" ===\n");

        CatalogManager.ShardMetadata meta = catalogManager.getShardMetadata(database, tableName);
        CatalogManager.DistributionInfo dist = catalogManager.getDistributionInfo(database, tableName);
        List<String> replicas = catalogManager.getReplicasForTable(database, tableName);
        List<String> walFragments = catalogManager.getWalFragments(database, tableName);

        if (meta == null) {
            sb.append("Sharding: NONE\n");
        } else if (meta.getType() == CatalogManager.ShardMetadata.ShardType.HORIZONTAL) {
            sb.append("Sharding: HORIZONTAL\n");
            sb.append("Shard column: ").append(meta.getShardColumn()).append("\n");
            sb.append("Value -> Node:\n");
            for (Map.Entry<String, String> e : meta.getValueToNode().entrySet()) {
                sb.append("  ").append(e.getKey()).append(" -> ").append(e.getValue()).append("\n");
            }
        } else if (meta.getType() == CatalogManager.ShardMetadata.ShardType.VERTICAL) {
            sb.append("Sharding: VERTICAL\n");
            sb.append("Node -> Columns:\n");
            for (Map.Entry<String, List<String>> e : meta.getNodeToColumns().entrySet()) {
                sb.append("  ").append(e.getKey()).append(" -> ").append(String.join(",", e.getValue())).append("\n");
            }
        } else {
            sb.append("Sharding: NONE\n");
        }

        sb.append("Distribution entry: ").append(dist != null ? dist.toString() : "none").append("\n");

        if (replicas != null && !replicas.isEmpty()) {
            sb.append("Replicas: ").append(String.join(", ", replicas)).append("\n");
        } else {
            sb.append("Replicas: none\n");
        }

        sb.append("WAL fragments: ").append(String.join(", ", walFragments)).append("\n");

        // Determine nodes to query for row counts
        Set<String> targetNodes = new HashSet<>();
        if (meta != null) {
            if (meta.getType() == CatalogManager.ShardMetadata.ShardType.HORIZONTAL) {
                targetNodes.addAll(meta.getValueToNode().values());
            } else if (meta.getType() == CatalogManager.ShardMetadata.ShardType.VERTICAL) {
                targetNodes.addAll(meta.getParticipatingNodes());
            }
        } else if (replicas != null && !replicas.isEmpty()) {
            targetNodes.addAll(replicas);
        } else if (dist != null) {
            targetNodes.add(dist.getNodeId());
        }

        if (targetNodes.isEmpty()) {
            sb.append("Nodes: none registered\n");
            return sb.toString().trim();
        }

        // Health check filtered to this table
        String healthErr = shardHealthService.validateNodesHealthyForShardNodes(
            database, tableName, targetNodes, getAllWalSequences(), nodeRegistry);
        if (healthErr != null) {
            sb.append("Health: ").append(healthErr).append("\n");
            return sb.toString().trim();
        }

        sb.append("Per-node row counts:\n");
        for (String nodeId : targetNodes) {
            long count = fetchRowCount(nodeId, database, tableName);
            sb.append("  ").append(nodeId).append(": ");
            if (count >= 0) {
                sb.append(count).append(" rows");
            } else {
                sb.append("unknown");
            }
            sb.append("\n");
        }

        return sb.toString().trim();
    }

    /**
     * Fetch row count by issuing SELECT * and parsing "Total rows:" line.
     */
    private long fetchRowCount(String nodeId, String database, String tableName) {
        NodeRegistry.NodeInfo node = nodeRegistry.getNode(nodeId);
        if (node == null) return -1;
        if (!node.isHealthy()) nodeRegistry.checkNodeHealth(node);
        if (!node.isHealthy()) return -1;
        try {
            HttpClientWrapper client = new HttpClientWrapper(node.getBaseUrl());
            String sql = "__DB:" + database + "__ SELECT * FROM " + tableName;
            String result = client.executeSQL(sql);
            // Look for "Total rows: N"
            for (String line : result.split("\\R")) {
                if (line.toLowerCase().contains("total rows")) {
                    String[] parts = line.split(":");
                    if (parts.length == 2) {
                        try {
                            return Long.parseLong(parts[1].trim());
                        } catch (NumberFormatException ignored) {}
                    }
                }
            }
        } catch (Exception e) {
            return -1;
        }
        return -1;
    }

    /**
     * Handles COPY MASTER command: packages the GCD workspace and ships via scp.
     * Syntax: COPY MASTER <host> <port> <destPath>
     * Example: COPY MASTER 192.168.1.105 22 /home/user/backup/nemo.tar.gz
     */
    private String handleCopyMaster(String sqlCommand) {
        String[] parts = sqlCommand.split("\\s+");
        if (parts.length < 5) {
            return "Syntax: COPY MASTER <host> <port> <destPath>";
        }
        String host = parts[2].trim();
        String port = parts[3].trim();
        String destPath = parts[4].trim();

        // Build tarball name in /tmp
        String tarName = "nemo_backup.tar.gz";
        String tarPath = "/tmp/" + tarName;

        // Paths to include (relative to project root)
        String[] includePaths = new String[] {
            "gdc_sharding.json",
            "gdc_replication.yaml",
            "master_data",
            "data/wal",
            "nodes",
            "users.csv",        // auth data
            "audit.csv",        // audit/logs if needed
            "dbms-test.jar" // built jar
        };

        // Tar command
        StringBuilder tarCmd = new StringBuilder();
        tarCmd.append("tar -czf ").append(tarPath);
        for (String p : includePaths) {
            tarCmd.append(" ").append(p);
        }

        // scp command
        String scpCmd = "scp -P " + port + " " + tarPath + " " + host + ":" + destPath;

        try {
            System.out.println("Creating backup archive...");
            int tarExit = runLocalCommand(tarCmd.toString());
            if (tarExit != 0) {
                return "ERROR: Failed to create tarball (exit " + tarExit + ")";
            }

            System.out.println("Transferring archive via scp...");
            int scpExit = runLocalCommand(scpCmd);
            if (scpExit != 0) {
                return "ERROR: SCP transfer failed (exit " + scpExit + ")";
            }

            return "Backup completed and sent to " + host + ":" + destPath;

        } catch (Exception e) {
            return "ERROR: Backup failed - " + e.getMessage();
        }
    }

    /**
     * Runs a local shell command and returns exit code.
     */
    private int runLocalCommand(String cmd) throws Exception {
        Process process = Runtime.getRuntime().exec(new String[]{"/bin/sh", "-c", cmd});
        process.getInputStream().transferTo(System.out);
        process.getErrorStream().transferTo(System.err);
        return process.waitFor();
    }

    /**
     * Interactive prompt wrapper for COPY MASTER.
     */
    private void handleCopyMasterInteractive(Scanner sc) {
        System.out.print("Enter destination host (e.g., 192.168.1.105): ");
        String host = sc.nextLine().trim();
        System.out.print("Enter SSH port (e.g., 22): ");
        String port = sc.nextLine().trim();
        System.out.print("Enter destination path (e.g., /home/user/nemo_backup.tar.gz): ");
        String dest = sc.nextLine().trim();

        String cmd = "COPY MASTER " + host + " " + port + " " + dest;
        String result = handleCopyMaster(cmd);
        System.out.println(result);
    }
    
    /**
     * Checks if command is a table operation.
     */
    private boolean isTableOperation(String upperCommand) {
        return upperCommand.startsWith("CREATE TABLE") ||
               upperCommand.startsWith("DROP TABLE") ||
               upperCommand.startsWith("TRUNCATE TABLE") ||
               upperCommand.startsWith("INSERT") ||
               upperCommand.startsWith("SELECT") ||
               upperCommand.startsWith("UPDATE") ||
               upperCommand.startsWith("DELETE FROM") ||
               upperCommand.startsWith("SHOW TABLES");
    }
    
    /**
     * Prepends database context to SQL command for slave execution.
     * Format: __DB:dbname__ ORIGINAL_COMMAND
     */
    private String prependDatabaseContext(String sqlCommand, String database) {
        if (database == null) {
            return sqlCommand;
        }
        return "__DB:" + database + "__ " + sqlCommand;
    }
    
    /**
     * Broadcasts database deletion to all slaves to clean up table data.
     */
    private void broadcastDatabaseDelete(String databaseName) {
        String deleteCmd = "__DELETE_DB:" + databaseName + "__";
        for (NodeRegistry.NodeInfo node : nodeRegistry.getAllNodes()) {
            if (node.isHealthy()) {
                try {
                    HttpClientWrapper client = new HttpClientWrapper(node.getBaseUrl());
                    client.executeSQL(deleteCmd);
                } catch (IOException e) {
                    System.err.println("Warning: Could not notify " + node.getNodeId() + " about database deletion");
                }
            }
        }
    }
    
    private boolean isWriteOperation(String sqlCommand) {
        String upperCommand = sqlCommand.toUpperCase().trim();
        // Note: DATABASE operations are handled locally, not forwarded
        return upperCommand.startsWith("INSERT") ||
               upperCommand.startsWith("UPDATE") ||
               upperCommand.startsWith("DELETE FROM") ||
               upperCommand.startsWith("CREATE TABLE") ||
               upperCommand.startsWith("DROP TABLE") ||
               upperCommand.startsWith("TRUNCATE TABLE");
    }
    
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
    
    private String getCurrentDatabase() {
        return databaseManager.getCurrentDatabase();
    }
    
    private String broadcastToReplicas(String sqlCommand, String username, 
                                       List<String> replicaNodes, 
                                       String databaseName, String tableName) {
        List<String> successfulNodes = new ArrayList<>();
        List<String> failedNodes = new ArrayList<>();
        
        for (String nodeId : replicaNodes) {
            NodeRegistry.NodeInfo node = nodeRegistry.getNode(nodeId);
            if (node == null) {
                failedNodes.add(nodeId + " (not found)");
                continue;
            }
            
            if (!node.isHealthy()) {
                nodeRegistry.checkNodeHealth(node);
                if (!node.isHealthy()) {
                    failedNodes.add(nodeId + " (unhealthy)");
                    continue;
                }
            }
            
            try {
                HttpClientWrapper client = new HttpClientWrapper(node.getBaseUrl());
                String result = client.executeSQL(sqlCommand);
                
                if (result.startsWith("ERROR") || result.startsWith("EXCEPTION")) {
                    failedNodes.add(nodeId + ": " + result);
                } else {
                    successfulNodes.add(nodeId);
                    if (successfulNodes.size() == 1) {
                        updateCatalogFromCommand(sqlCommand, nodeId);
                    }
                }
            } catch (IOException e) {
                failedNodes.add(nodeId + ": " + e.getMessage());
            }
        }
        
        if (failedNodes.isEmpty()) {
            return String.format("Successfully replicated to %d slave(s): %s", 
                successfulNodes.size(), String.join(", ", successfulNodes));
        } else if (successfulNodes.isEmpty()) {
            return "ERROR: Failed to replicate to all slaves. Failures: " + String.join("; ", failedNodes);
        } else {
            return String.format("WARNING: Partial replication. Success: %s. Failures: %s",
                String.join(", ", successfulNodes), String.join("; ", failedNodes));
        }
    }
    
    private String routeToAnyReplica(String sqlCommand, String username, List<String> replicaNodes) {
        for (String nodeId : replicaNodes) {
            NodeRegistry.NodeInfo node = nodeRegistry.getNode(nodeId);
            if (node == null) continue;
            
            if (!node.isHealthy()) {
                nodeRegistry.checkNodeHealth(node);
                if (!node.isHealthy()) continue;
            }
            
            try {
                HttpClientWrapper client = new HttpClientWrapper(node.getBaseUrl());
                String result = client.executeSQL(sqlCommand);
                
                if (!result.startsWith("ERROR") && !result.startsWith("EXCEPTION")) {
                    return result;
                }
            } catch (IOException e) {
                continue;
            }
        }
        
        return "ERROR: All slave nodes failed. Unable to execute query.";
    }
    
    private String forwardToSlaveNode(String sqlCommand, String username) {
        NodeRegistry.NodeInfo node = nodeRegistry.getFirstAvailableNode();
        
        if (node == null) {
            return "ERROR: No slave nodes available. Please ensure at least one slave node is running.";
        }
        
        if (!node.isHealthy()) {
            return "ERROR: Slave node " + node.getNodeId() + " is not healthy. Please check node status.";
        }
        
        try {
            HttpClientWrapper client = new HttpClientWrapper(node.getBaseUrl());
            String result = client.executeSQL(sqlCommand);
            // Only update catalog if command succeeded
            if (!result.startsWith("ERROR") && !result.startsWith("EXCEPTION")) {
                updateCatalogFromCommand(sqlCommand, node.getNodeId());
            }
            return result;
        } catch (IOException e) {
            return "ERROR: Failed to communicate with slave node " + node.getNodeId() + ": " + e.getMessage();
        }
    }

    private String forwardToSpecificNode(String sqlCommand, String nodeId) {
        NodeRegistry.NodeInfo node = nodeRegistry.getNode(nodeId);
        if (node == null) {
            return "ERROR: Node " + nodeId + " not found";
        }

        nodeRegistry.checkNodeHealth(node);
        if (!node.isHealthy()) {
            return "ERROR: Node " + nodeId + " is not healthy";
        }

        try {
            // System.err.println("[FORWARD] Sending to " + nodeId + ": " + sqlCommand.substring(0, Math.min(100, sqlCommand.length())));
            HttpClientWrapper client = new HttpClientWrapper(node.getBaseUrl());
            String result = client.executeSQL(sqlCommand);
            // System.err.println("[FORWARD] Response from " + nodeId + ": " + result.substring(0, Math.min(100, result.length())));
            return result;
        } catch (IOException e) {
            // System.err.println("[FORWARD] Exception from " + nodeId + ": " + e.getMessage());
            return "ERROR: Failed to communicate with node " + nodeId + ": " + e.getMessage();
        }
    }

    private String handleShardedCreate(String sqlCommand, String currentDb) {
        String upper = sqlCommand.toUpperCase();
        boolean horizontal = upper.contains("SHARD HORIZONTAL");
        boolean vertical = upper.contains("SHARD VERTICAL");

        if (horizontal && vertical) {
            return "ERROR: Please specify only one sharding type (horizontal or vertical).";
        }
        if (!horizontal && !vertical) {
            return "ERROR: SHARD clause detected but type not specified.";
        }

        String tableName = extractTableName(sqlCommand);
        if (tableName == null) {
            return "Syntax error: Could not parse table name";
        }

        List<String> columns = parseColumnsFromCreate(sqlCommand);
        if (columns.isEmpty()) {
            return "Syntax error: Could not parse column list for CREATE TABLE";
        }

        String baseCreate = stripShardingClause(sqlCommand);

        if (horizontal) {
            HorizontalConfig config = parseHorizontalConfig(sqlCommand, columns);
            if (config.error != null) {
                return config.error;
            }
            String healthErr = validateNodesHealthyForNewShard(config.valueToNode.values());
            if (healthErr != null) {
                return healthErr;
            }

            String cmdWithDb = prependDatabaseContext(baseCreate, currentDb);
            List<String> createdOn = new ArrayList<>();
            // System.err.println("[SHARD] Creating horizontal shard for " + tableName + " with nodes: " + config.valueToNode);
            
            // Log to WAL so all nodes know about this table creation
            long walSeq = wal.logBeforeWrite(currentDb, tableName, "CREATE", baseCreate);
            // System.err.println("[SHARD] WAL sequence: " + walSeq);
            
            for (String nodeId : new HashSet<>(config.valueToNode.values())) {
                // System.err.println("[SHARD] Forwarding to node: " + nodeId);
                // Include WAL sequence in command
                String cmdWithSeq = "__SEQ:" + currentDb + "." + tableName + ":" + walSeq + "__ " + cmdWithDb;
                String result = forwardToSpecificNode(cmdWithSeq, nodeId);
                // System.err.println("[SHARD] Result: " + result);
                if (result.startsWith("ERROR") || result.startsWith("EXCEPTION")) {
                    wal.markRolledBack(currentDb, tableName, walSeq);
                    return "ERROR: Failed to create horizontal shard on " + nodeId + ": " + result;
                }
                createdOn.add(nodeId);
            }
            
            // Mark WAL as committed
            wal.markCommitted(currentDb, tableName, walSeq);
            // System.err.println("[SHARD] WAL committed");

            catalogManager.registerTableSchema(currentDb, tableName, columns);
            catalogManager.registerHorizontalShard(currentDb, tableName, config.shardColumn, config.valueToNode, columns);
            catalogManager.registerTable(currentDb, tableName, createdOn.get(0), CatalogManager.DistributionInfo.DistributionType.FRAGMENT);
            databaseManager.registerTable(currentDb, tableName);
            return "Created horizontally sharded table " + tableName + " across nodes: " + String.join(", ", createdOn);
        } else {
            VerticalConfig config = parseVerticalConfig(sqlCommand, columns);
            if (config.error != null) {
                return config.error;
            }
            String healthErr = validateNodesHealthyForNewShard(config.nodeToColumns.keySet());
            if (healthErr != null) {
                return healthErr;
            }

            List<String> createdOn = new ArrayList<>();
            // System.err.println("[SHARD] Creating vertical shard for " + tableName + " with node->columns: " + config.nodeToColumns);
            
            // Log to WAL so all nodes know about this table creation
            long walSeq = wal.logBeforeWrite(currentDb, tableName, "CREATE", baseCreate);
            // System.err.println("[SHARD] WAL sequence: " + walSeq);
            
            for (Map.Entry<String, List<String>> entry : config.nodeToColumns.entrySet()) {
                String nodeId = entry.getKey();
                List<String> colsForNode = new ArrayList<>(entry.getValue());
                String createSql = "CREATE TABLE " + tableName + " (" + String.join(",", colsForNode) + ")";
                String cmdWithDb = prependDatabaseContext(createSql, currentDb);
                // System.err.println("[SHARD] Forwarding to node: " + nodeId + " with columns: " + colsForNode);
                // Include WAL sequence in command
                String cmdWithSeq = "__SEQ:" + currentDb + "." + tableName + ":" + walSeq + "__ " + cmdWithDb;
                String result = forwardToSpecificNode(cmdWithSeq, nodeId);
                // System.err.println("[SHARD] Result: " + result);
                if (result.startsWith("ERROR") || result.startsWith("EXCEPTION")) {
                    wal.markRolledBack(currentDb, tableName, walSeq);
                    return "ERROR: Failed to create vertical shard on " + nodeId + ": " + result;
                }
                createdOn.add(nodeId);
            }
            
            // Mark WAL as committed
            wal.markCommitted(currentDb, tableName, walSeq);
            // System.err.println("[SHARD] WAL committed");

            catalogManager.registerTableSchema(currentDb, tableName, columns);
            catalogManager.registerVerticalShard(currentDb, tableName, config.nodeToColumns, columns);
            catalogManager.registerTable(currentDb, tableName, createdOn.get(0), CatalogManager.DistributionInfo.DistributionType.FRAGMENT);
            databaseManager.registerTable(currentDb, tableName);
            return "Created vertically sharded table " + tableName + " across nodes: " + String.join(", ", createdOn);
        }
    }

    private String handleHorizontalOperation(String sqlCommand,
                                             String upperCommand,
                                             String database,
                                             String tableName,
                                             CatalogManager.ShardMetadata meta) {
        String shardColumn = meta.getShardColumn();
        Map<String, String> valueToNode = meta.getValueToNode();

        if (upperCommand.startsWith("INSERT")) {
            List<String> values = parseInsertValues(sqlCommand);
            if (values == null) {
                return "Syntax error: Could not parse INSERT values for sharded table.";
            }
            int idx = meta.getColumns().indexOf(shardColumn);
            if (idx < 0 || idx >= values.size()) {
                return "ERROR: Shard column '" + shardColumn + "' not found in INSERT values.";
            }
            String shardValue = values.get(idx).replaceAll("^['\"]|['\"]$", "");  // Strip quotes
            String nodeId = valueToNode.get(shardValue);
            if (nodeId == null) {
                return "ERROR: No shard mapping for value '" + shardValue + "'";
            }
            String healthErr = validateNodesHealthyForFragment(database, tableName, nodeId, shardValue);
            if (healthErr != null) {
                return healthErr;
            }

            // Generate ID centrally on master
            long newId = nextHorizontalId(database, tableName);
            List<String> valuesWithId = new ArrayList<>();
            valuesWithId.add(String.valueOf(newId));
            valuesWithId.addAll(values);
            
            // Rebuild INSERT statement with generated ID
            String modifiedInsert = "INSERT INTO " + tableName + " VALUES (" + String.join(",", valuesWithId) + ")";

            String fragmentId = nodeId + "_" + shardValue;
            long walSeq = wal.logBeforeWriteFragment(database, tableName, fragmentId, extractOperation(upperCommand), modifiedInsert);
            String commandWithContext = prependDatabaseContext(modifiedInsert, database);
            commandWithContext = "__SEQ:" + database + "." + tableName + "__" + fragmentId + ":" + walSeq + "__ " + commandWithContext;

            String result = forwardToSpecificNode(commandWithContext, nodeId);
            if (result.startsWith("ERROR") || result.startsWith("EXCEPTION")) {
                wal.markRolledBack(database, tableName, fragmentId, walSeq);
            } else {
                wal.markCommitted(database, tableName, fragmentId, walSeq);
            }
            return result;
        }

        if (upperCommand.startsWith("SELECT")) {
            String shardValue = extractWhereEquality(sqlCommand, shardColumn);
            Set<String> targetNodes = new HashSet<>();
            if (shardValue != null) {
                String nodeId = valueToNode.get(shardValue);
                if (nodeId == null) {
                    return "ERROR: No shard mapping for value '" + shardValue + "'";
                }
                targetNodes.add(nodeId);
            } else {
                targetNodes.addAll(valueToNode.values());
            }
            String healthErr = validateNodesHealthyForShardNodes(database, tableName, targetNodes);
            if (healthErr != null) {
                return healthErr;
            }
            return aggregateSelectAcrossNodes(sqlCommand, database, targetNodes);
        }

        if (upperCommand.startsWith("UPDATE") || upperCommand.startsWith("DELETE FROM")) {
            String shardValue = extractWhereEquality(sqlCommand, shardColumn);
            if (shardValue == null) {
                return "ERROR: Horizontal shards require WHERE on shard column '" + shardColumn + "' for updates/deletes.";
            }
            String nodeId = valueToNode.get(shardValue);
            if (nodeId == null) {
                return "ERROR: No shard mapping for value '" + shardValue + "'";
            }
            String healthErr = validateNodesHealthyForFragment(database, tableName, nodeId, shardValue);
            if (healthErr != null) {
                return healthErr;
            }
            String fragmentId = nodeId + "_" + shardValue;
            long walSeq = wal.logBeforeWriteFragment(database, tableName, fragmentId, extractOperation(upperCommand), sqlCommand);
            String commandWithContext = prependDatabaseContext(sqlCommand, database);
            commandWithContext = "__SEQ:" + database + "." + tableName + "__" + fragmentId + ":" + walSeq + "__ " + commandWithContext;
            String result = forwardToSpecificNode(commandWithContext, nodeId);
            if (result.startsWith("ERROR") || result.startsWith("EXCEPTION")) {
                wal.markRolledBack(database, tableName, fragmentId, walSeq);
            } else {
                wal.markCommitted(database, tableName, fragmentId, walSeq);
            }
            return result;
        }

        if (upperCommand.startsWith("TRUNCATE TABLE") || upperCommand.startsWith("DROP TABLE")) {
            StringBuilder sb = new StringBuilder();
            for (String nodeId : new HashSet<>(valueToNode.values())) {
                String fragmentId = nodeId + "_ALL";
                long walSeq = wal.logBeforeWriteFragment(database, tableName, fragmentId, extractOperation(upperCommand), sqlCommand);
                String cmd = "__SEQ:" + database + "." + tableName + "__" + fragmentId + ":" + walSeq + "__ " + prependDatabaseContext(sqlCommand, database);
                String result = forwardToSpecificNode(cmd, nodeId);
                if (result.startsWith("ERROR") || result.startsWith("EXCEPTION")) {
                    wal.markRolledBack(database, tableName, fragmentId, walSeq);
                } else {
                    wal.markCommitted(database, tableName, fragmentId, walSeq);
                }
                sb.append("[").append(nodeId).append("] ").append(result).append("\n");
            }
            return sb.toString().trim();
        }

        return "ERROR: Operation not supported for horizontal sharding yet.";
    }

    private String handleVerticalOperation(String sqlCommand,
                                           String upperCommand,
                                           String database,
                                           String tableName,
                                           CatalogManager.ShardMetadata meta) {
        Map<String, List<String>> nodeToColumns = meta.getNodeToColumns();
        List<String> allColumns = meta.getColumns();

        if (upperCommand.startsWith("INSERT")) {
            List<String> values = parseInsertValues(sqlCommand);
            if (values == null || values.size() != allColumns.size()) {
                return "ERROR: INSERT values must match column count for vertically sharded table.";
            }
            long newId = nextVerticalId(database, tableName);
            StringBuilder response = new StringBuilder();

            for (Map.Entry<String, List<String>> entry : nodeToColumns.entrySet()) {
                String nodeId = entry.getKey();
                List<String> cols = entry.getValue();
                List<String> nodeValues = new ArrayList<>();
                nodeValues.add(String.valueOf(newId));
                for (String col : cols) {
                    int idx = allColumns.indexOf(col);
                    if (idx < 0) {
                        return "ERROR: Column '" + col + "' missing in table definition.";
                    }
                    nodeValues.add(values.get(idx));
                }
                String nodeInsert = "INSERT INTO " + tableName + " VALUES (" + String.join(",", nodeValues) + ")";
                String healthErr = validateNodesHealthyForShardNodes(database, tableName, List.of(nodeId));
                if (healthErr != null) {
                    return healthErr;
                }
                String fragmentId = nodeId;
                long walSeq = wal.logBeforeWriteFragment(database, tableName, fragmentId, "INSERT", nodeInsert);
                String cmd = "__SEQ:" + database + "." + tableName + "__" + fragmentId + ":" + walSeq + "__ " + prependDatabaseContext(nodeInsert, database);
                String result = forwardToSpecificNode(cmd, nodeId);
                if (result.startsWith("ERROR") || result.startsWith("EXCEPTION")) {
                    wal.markRolledBack(database, tableName, fragmentId, walSeq);
                    return "ERROR: Insert failed on node " + nodeId + ": " + result;
                } else {
                    wal.markCommitted(database, tableName, fragmentId, walSeq);
                }
                response.append("[").append(nodeId).append("] ").append(result).append("\n");
            }
            return response.toString().trim();
        }

        if (upperCommand.startsWith("SELECT")) {
            List<String> requestedColumns = parseSelectColumns(sqlCommand);
            boolean selectAll = requestedColumns.isEmpty();
            String whereColumn = extractWhereColumn(sqlCommand);
            String whereValue = whereColumn != null ? extractWhereEquality(sqlCommand, whereColumn) : null;

            // If all requested columns live on one node, route directly.
            String singleNode = findSingleNodeForColumns(requestedColumns, nodeToColumns);
            if (singleNode != null && (whereColumn == null || nodeToColumns.get(singleNode).contains(whereColumn) || "ID".equalsIgnoreCase(whereColumn))) {
                String command = sqlCommand;
                if (!selectAll) {
                    command = "SELECT " + String.join(",", requestedColumns) + " FROM " + tableName;
                    if (whereColumn != null && whereValue != null) {
                        command += " WHERE " + whereColumn + "=" + whereValue;
                    }
                }
                String healthErr = validateNodesHealthyForShardNodes(database, tableName, List.of(singleNode));
                if (healthErr != null) {
                    return healthErr;
                }
                return forwardToSpecificNode(prependDatabaseContext(command, database), singleNode);
            }

            // Otherwise hit all relevant nodes and aggregate raw outputs.
            Set<String> targetNodes = new HashSet<>();
            if (selectAll) {
                targetNodes.addAll(nodeToColumns.keySet());
            } else {
                for (Map.Entry<String, List<String>> entry : nodeToColumns.entrySet()) {
                    for (String col : requestedColumns) {
                        if (entry.getValue().contains(col)) {
                            targetNodes.add(entry.getKey());
                        }
                    }
                }
            }
            String healthErr = validateNodesHealthyForShardNodes(database, tableName, targetNodes);
            if (healthErr != null) {
                return healthErr;
            }
            Map<String, String> perNodeResults = new LinkedHashMap<>();
            for (String nodeId : targetNodes) {
                String cols = selectAll ? "*" : buildColumnSubset(requestedColumns, nodeToColumns.get(nodeId));
                String selectSql = "SELECT " + cols + " FROM " + tableName;
                if (whereColumn != null && (nodeToColumns.get(nodeId).contains(whereColumn) || "ID".equalsIgnoreCase(whereColumn))) {
                    if (whereValue != null) {
                        selectSql += " WHERE " + whereColumn + "=" + whereValue;
                    }
                }
                String result = forwardToSpecificNode(prependDatabaseContext(selectSql, database), nodeId);
                perNodeResults.put(nodeId, result);
            }
            String merged = aggregateVerticalSelect(perNodeResults);
            return merged != null ? merged : formatPerNode(perNodeResults);
        }

        if (upperCommand.startsWith("UPDATE")) {
            String whereColumn = extractWhereColumn(sqlCommand);
            String whereValue = whereColumn != null ? extractWhereEquality(sqlCommand, whereColumn) : null;
            if (whereColumn == null || whereValue == null || !"ID".equalsIgnoreCase(whereColumn)) {
                return "ERROR: Vertical shard updates currently require WHERE id=<value>";
            }

            String setColumn = extractSetColumn(sqlCommand);
            String setValue = extractSetValue(sqlCommand);
            if (setColumn == null || setValue == null) {
                return "ERROR: Could not parse SET clause";
            }

            String targetNode = findNodeForColumn(setColumn, nodeToColumns);
            if (targetNode == null) {
                return "ERROR: Column '" + setColumn + "' not found in vertical shards.";
            }
            String healthErr = validateNodesHealthyForShardNodes(database, tableName, List.of(targetNode));
            if (healthErr != null) {
                return healthErr;
            }

            String fragmentId = targetNode;
            long walSeq = wal.logBeforeWriteFragment(database, tableName, fragmentId, "UPDATE", sqlCommand);
            String cmd = "__SEQ:" + database + "." + tableName + "__" + fragmentId + ":" + walSeq + "__ " + prependDatabaseContext(sqlCommand, database);
            String result = forwardToSpecificNode(cmd, targetNode);
            if (result.startsWith("ERROR") || result.startsWith("EXCEPTION")) {
                wal.markRolledBack(database, tableName, fragmentId, walSeq);
            } else {
                wal.markCommitted(database, tableName, fragmentId, walSeq);
            }
            return result;
        }

        if (upperCommand.startsWith("DELETE FROM")) {
            String whereColumn = extractWhereColumn(sqlCommand);
            String whereValue = whereColumn != null ? extractWhereEquality(sqlCommand, whereColumn) : null;
            if (whereColumn == null || whereValue == null || !"ID".equalsIgnoreCase(whereColumn)) {
                return "ERROR: Vertical shard deletes currently require WHERE id=<value>";
            }
            StringBuilder sb = new StringBuilder();
            for (String nodeId : nodeToColumns.keySet()) {
                String fragmentId = nodeId;
                long walSeq = wal.logBeforeWriteFragment(database, tableName, fragmentId, "DELETE", sqlCommand);
                String cmd = "__SEQ:" + database + "." + tableName + "__" + fragmentId + ":" + walSeq + "__ " + prependDatabaseContext(sqlCommand, database);
                String result = forwardToSpecificNode(cmd, nodeId);
                if (result.startsWith("ERROR") || result.startsWith("EXCEPTION")) {
                    wal.markRolledBack(database, tableName, fragmentId, walSeq);
                } else {
                    wal.markCommitted(database, tableName, fragmentId, walSeq);
                }
                sb.append("[").append(nodeId).append("] ").append(result).append("\n");
            }
            return sb.toString().trim();
        }

        if (upperCommand.startsWith("TRUNCATE TABLE") || upperCommand.startsWith("DROP TABLE")) {
            StringBuilder sb = new StringBuilder();
            for (String nodeId : nodeToColumns.keySet()) {
                String fragmentId = nodeId;
                long walSeq = wal.logBeforeWriteFragment(database, tableName, fragmentId, extractOperation(upperCommand), sqlCommand);
                String cmd = "__SEQ:" + database + "." + tableName + "__" + fragmentId + ":" + walSeq + "__ " + prependDatabaseContext(sqlCommand, database);
                String result = forwardToSpecificNode(cmd, nodeId);
                if (result.startsWith("ERROR") || result.startsWith("EXCEPTION")) {
                    wal.markRolledBack(database, tableName, fragmentId, walSeq);
                } else {
                    wal.markCommitted(database, tableName, fragmentId, walSeq);
                }
                sb.append("[").append(nodeId).append("] ").append(result).append("\n");
            }
            return sb.toString().trim();
        }

        return "ERROR: Operation not supported for vertical sharding yet.";
    }

    private String stripShardingClause(String sqlCommand) {
        String upper = sqlCommand.toUpperCase();
        int shardIdx = upper.indexOf("SHARD");
        if (shardIdx > 0) {
            return sqlCommand.substring(0, shardIdx).trim();
        }
        return sqlCommand;
    }

    private List<String> parseColumnsFromCreate(String sqlCommand) {
        int open = sqlCommand.indexOf('(');
        int close = sqlCommand.indexOf(')');
        if (open < 0 || close < 0 || close <= open) {
            return List.of();
        }
        String colPart = sqlCommand.substring(open + 1, close);
        String[] parts = colPart.split(",");
        List<String> columns = new ArrayList<>();
        for (String p : parts) {
            String c = p.trim();
            if (!c.isEmpty()) {
                columns.add(c);
            }
        }
        return columns;
    }

    private HorizontalConfig parseHorizontalConfig(String sqlCommand, List<String> columns) {
        HorizontalConfig config = new HorizontalConfig();
        int shardIdx = sqlCommand.toUpperCase().indexOf("SHARD HORIZONTAL");
        int open = sqlCommand.indexOf('(', shardIdx);
        int close = sqlCommand.indexOf(')', open);
        if (open < 0 || close < 0) {
            config.error = "Syntax error: SHARD HORIZONTAL requires mapping in parentheses.";
            return config;
        }
        String mapping = sqlCommand.substring(open + 1, close);
        Map<String, String> map = new LinkedHashMap<>();
        String shardColumn = null;
        for (String entry : mapping.split(",")) {
            String e = entry.trim();
            if (e.isEmpty()) continue;
            int colon = e.indexOf(':');
            if (colon < 0) {
                config.error = "Syntax error in shard mapping: " + e;
                return config;
            }
            String left = e.substring(0, colon).trim();
            String nodeId = e.substring(colon + 1).trim();
            String valuePart = left;
            if (left.contains("-")) {
                String[] parts = left.split("-", 2);
                String candidate = parts[0].trim();
                if (shardColumn == null) {
                    shardColumn = candidate;
                } else if (!shardColumn.equalsIgnoreCase(candidate)) {
                    config.error = "Multiple shard columns specified. Only one horizontal shard column is supported.";
                    return config;
                }
                valuePart = parts[1].trim();
            } else if (left.contains("=")) {
                String[] parts = left.split("=", 2);
                String candidate = parts[0].trim();
                if (shardColumn == null) {
                    shardColumn = candidate;
                } else if (!shardColumn.equalsIgnoreCase(candidate)) {
                    config.error = "Multiple shard columns specified. Only one horizontal shard column is supported.";
                    return config;
                }
                valuePart = parts[1].trim();
            } else if (shardColumn == null) {
                config.error = "Shard column must be specified at least once using column-value format.";
                return config;
            }
            if (shardColumn == null) {
                config.error = "Shard column could not be determined.";
                return config;
            }
            if (!columns.contains(shardColumn)) {
                config.error = "Shard column '" + shardColumn + "' not present in table definition.";
                return config;
            }
            if (valuePart.isEmpty() || nodeId.isEmpty()) {
                config.error = "Invalid shard entry: " + e;
                return config;
            }
            map.put(valuePart, nodeId);
        }
        config.shardColumn = shardColumn;
        config.valueToNode = map;
        if (map.isEmpty()) {
            config.error = "No shard mappings provided.";
        }
        return config;
    }

    private VerticalConfig parseVerticalConfig(String sqlCommand, List<String> columns) {
        VerticalConfig config = new VerticalConfig();
        int shardIdx = sqlCommand.toUpperCase().indexOf("SHARD VERTICAL");
        int open = sqlCommand.indexOf('(', shardIdx);
        int close = sqlCommand.indexOf(')', open);
        if (open < 0 || close < 0) {
            config.error = "Syntax error: SHARD VERTICAL requires mapping in parentheses.";
            return config;
        }
        String mapping = sqlCommand.substring(open + 1, close);
        Map<String, List<String>> nodeToCols = new LinkedHashMap<>();
        Set<String> seenColumns = new HashSet<>();
        for (String entry : mapping.split(",")) {
            String e = entry.trim();
            if (e.isEmpty()) continue;
            int colon = e.indexOf(':');
            if (colon < 0) {
                config.error = "Syntax error in shard mapping: " + e;
                return config;
            }
            String column = e.substring(0, colon).trim();
            String nodeId = e.substring(colon + 1).trim();
            if (!columns.contains(column)) {
                config.error = "Column '" + column + "' not present in table definition.";
                return config;
            }
            nodeToCols.computeIfAbsent(nodeId, k -> new ArrayList<>()).add(column);
            seenColumns.add(column);
        }
        if (!seenColumns.containsAll(columns)) {
            config.error = "All columns must be assigned to shards for vertical sharding.";
            return config;
        }
        config.nodeToColumns = nodeToCols;
        return config;
    }

    private String validateNodesHealthy(Collection<String> nodeIds) {
        Map<String, Long> masterSequences = getAllWalSequences();
        for (String nodeId : nodeIds) {
            NodeRegistry.NodeInfo node = nodeRegistry.getNode(nodeId);
            if (node == null) {
                return "ERROR: Node '" + nodeId + "' is not registered.";
            }
            nodeRegistry.checkNodeHealthWithSequences(node, masterSequences, null);
            if (!node.isHealthy()) {
                return "ERROR: Node '" + nodeId + "' is unhealthy.";
            }
            if (!node.isInSync()) {
                return "ERROR: Node '" + nodeId + "' is out of sync with master WAL.";
            }
        }
        return null;
    }

    /**
     * Validates nodes are healthy for creating a NEW sharded table (only checks reachability, not full sync).
     */
    private String validateNodesHealthyForNewShard(Collection<String> nodeIds) {
        for (String nodeId : nodeIds) {
            NodeRegistry.NodeInfo node = nodeRegistry.getNode(nodeId);
            if (node == null) {
                return "ERROR: Node '" + nodeId + "' is not registered.";
            }
            
            // Just check if reachable
            if (!node.isHealthy()) {
                nodeRegistry.checkNodeHealth(node);
                if (!node.isHealthy()) {
                    return "ERROR: Node '" + nodeId + "' is unhealthy.";
                }
            }
        }
        return null;
    }

    /**
     * Validates node health/sync for a specific fragment, ignoring fragments not owned by the node.
     */
    private String validateNodesHealthyForFragment(String database, String tableName, String nodeId, String shardValue) {
        NodeRegistry.NodeInfo node = nodeRegistry.getNode(nodeId);
        if (node == null) {
            return "ERROR: Node '" + nodeId + "' is not registered.";
        }
        Map<String, Long> masterSequences = getAllWalSequences();
        java.util.function.Predicate<String> filter = key -> {
            // key formats: db.table (unsharded) or db.table__suffix
            if (!key.startsWith(database + "." + tableName)) {
                return true; // other tables still matter
            }
            int idx = key.indexOf("__");
            if (idx < 0) {
                return true; // unsharded table
            }
            String fragment = key.substring(idx + 2);
            // horizontal fragment pattern: <nodeId>_<value>
            if (fragment.startsWith(nodeId + "_")) {
                return true;
            }
            // vertical fragment pattern: <nodeId>
            return fragment.equals(nodeId);
        };
        nodeRegistry.checkNodeHealthWithSequences(node, masterSequences, filter);
        if (!node.isHealthy()) {
            return "ERROR: Node '" + nodeId + "' is unhealthy.";
        }
        if (!node.isInSync()) {
            return "ERROR: Node '" + nodeId + "' is out of sync with master WAL.";
        }
        return null;
    }

    /**
     * Validates node health/sync for all fragments of this table that a node owns.
     * Filters WAL keys so unrelated fragments on other nodes do not mark this node out-of-sync.
     */
    private String validateNodesHealthyForShardNodes(String database, String tableName, Collection<String> nodeIds) {
        Map<String, Long> masterSequences = getAllWalSequences();
        for (String nodeId : nodeIds) {
            NodeRegistry.NodeInfo node = nodeRegistry.getNode(nodeId);
            if (node == null) {
                return "ERROR: Node '" + nodeId + "' is not registered.";
            }
            java.util.function.Predicate<String> filter = key -> {
                if (!key.startsWith(database + "." + tableName)) {
                    return true;
                }
                int idx = key.indexOf("__");
                if (idx < 0) {
                    return true; // unsharded table key
                }
                String fragment = key.substring(idx + 2);
                if (fragment.startsWith(nodeId + "_")) {
                    return true; // horizontal shard owned by this node
                }
                return fragment.equals(nodeId); // vertical shard owned by this node
            };
            nodeRegistry.checkNodeHealthWithSequences(node, masterSequences, filter);
            if (!node.isHealthy()) {
                return "ERROR: Node '" + nodeId + "' is unhealthy.";
            }
            if (!node.isInSync()) {
                return "ERROR: Node '" + nodeId + "' is out of sync with master WAL.";
            }
        }
        return null;
    }

    private List<String> parseInsertValues(String sqlCommand) {
        int open = sqlCommand.indexOf('(');
        int close = sqlCommand.lastIndexOf(')');
        if (open < 0 || close < open) {
            return null;
        }
        String valuesStr = sqlCommand.substring(open + 1, close);
        String[] parts = valuesStr.split(",");
        List<String> values = new ArrayList<>();
        for (String p : parts) {
            values.add(p.trim());
        }
        return values;
    }

    private String extractWhereEquality(String sqlCommand, String column) {
        int whereIdx = sqlCommand.toUpperCase().indexOf("WHERE");
        if (whereIdx < 0) {
            return null;
        }
        String wherePart = sqlCommand.substring(whereIdx + 5).trim();
        String[] pieces = wherePart.split("=");
        if (pieces.length != 2) {
            return null;
        }
        String whereColumn = pieces[0].trim();
        if (!whereColumn.equalsIgnoreCase(column)) {
            return null;
        }
        return pieces[1].trim().replaceAll("^\"|\"$", "");
    }

    private String extractWhereColumn(String sqlCommand) {
        int whereIdx = sqlCommand.toUpperCase().indexOf("WHERE");
        if (whereIdx < 0) {
            return null;
        }
        String wherePart = sqlCommand.substring(whereIdx + 5).trim();
        String[] pieces = wherePart.split("=");
        if (pieces.length != 2) {
            return null;
        }
        return pieces[0].trim();
    }

    private List<String> parseSelectColumns(String sqlCommand) {
        String upper = sqlCommand.toUpperCase();
        int selectIdx = upper.indexOf("SELECT");
        int fromIdx = upper.indexOf("FROM");
        if (selectIdx < 0 || fromIdx < 0 || fromIdx <= selectIdx + 6) {
            return List.of();
        }
        String colsPart = sqlCommand.substring(selectIdx + 6, fromIdx).trim();
        if (colsPart.equals("*")) {
            return List.of();
        }
        List<String> cols = new ArrayList<>();
        for (String c : colsPart.split(",")) {
            cols.add(c.trim());
        }
        return cols;
    }

    private String aggregateSelectAcrossNodes(String sqlCommand, String database, Collection<String> nodeIds) {
        Map<String, String> perNodeResults = new LinkedHashMap<>();
        for (String nodeId : nodeIds) {
            String result = forwardToSpecificNode(prependDatabaseContext(sqlCommand, database), nodeId);
            perNodeResults.put(nodeId, result);
        }

        String merged = tryAggregateSelectResults(perNodeResults);
        return merged != null ? merged : formatPerNode(perNodeResults);
    }

    private String aggregateVerticalSelect(Map<String, String> perNodeResults) {
        if (perNodeResults.isEmpty()) {
            return null;
        }

        String title = null;
        List<String> columnOrder = new ArrayList<>();
        Map<String, Map<String, String>> rowsById = new LinkedHashMap<>();
        List<String> idOrder = new ArrayList<>();

        for (Map.Entry<String, String> entry : perNodeResults.entrySet()) {
            String raw = entry.getValue();
            if (raw == null || raw.startsWith("ERROR") || raw.startsWith("EXCEPTION")) {
                return null;
            }
            SelectResult parsed = parseSelectResult(raw);
            if (parsed == null || parsed.headers.isEmpty()) {
                return null;
            }
            if (title == null && parsed.title != null) {
                title = parsed.title;
            }

            int idIndex = -1;
            for (int i = 0; i < parsed.headers.size(); i++) {
                String h = parsed.headers.get(i);
                if ("id".equalsIgnoreCase(h)) {
                    idIndex = i;
                }
                if (!columnOrder.contains(h)) {
                    columnOrder.add(h);
                }
            }
            if (idIndex < 0) {
                return null; // need id to stitch rows
            }

            for (String row : parsed.rows) {
                String[] values = row.split(",", -1);
                if (idIndex >= values.length) {
                    continue;
                }
                String idVal = values[idIndex].trim();
                if (idVal.isEmpty()) {
                    continue;
                }
                Map<String, String> rowMap = rowsById.computeIfAbsent(idVal, k -> {
                    idOrder.add(k);
                    return new LinkedHashMap<>();
                });
                for (int i = 0; i < Math.min(parsed.headers.size(), values.length); i++) {
                    String col = parsed.headers.get(i);
                    rowMap.put(col, values[i].trim());
                }
            }
        }

        if (columnOrder.isEmpty() || rowsById.isEmpty()) {
            return null;
        }

        // ensure id is first
        columnOrder.removeIf(h -> "id".equalsIgnoreCase(h));
        columnOrder.add(0, "id");

        String header = String.join(",", columnOrder);
        StringBuilder sb = new StringBuilder();
        sb.append(formatTitle(title)).append("\n");
        sb.append(header).append("\n");
        sb.append("-".repeat(header.length())).append("\n");
        for (String idVal : idOrder) {
            Map<String, String> rowMap = rowsById.get(idVal);
            List<String> cells = new ArrayList<>();
            for (String col : columnOrder) {
                cells.add(rowMap.getOrDefault(col, ""));
            }
            sb.append(String.join(",", cells)).append("\n");
        }
        sb.append("Total rows: ").append(rowsById.size());
        return sb.toString().trim();
    }

    private String tryAggregateSelectResults(Map<String, String> perNodeResults) {
        if (perNodeResults.isEmpty()) {
            return null;
        }

        List<String> columnOrder = new ArrayList<>();
        String title = null;
        List<String> mergedRows = new ArrayList<>();
        Map<String, Integer> perNodeCounts = new LinkedHashMap<>();

        for (Map.Entry<String, String> entry : perNodeResults.entrySet()) {
            String nodeId = entry.getKey();
            String raw = entry.getValue();

            if (raw == null || raw.startsWith("ERROR") || raw.startsWith("EXCEPTION")) {
                return null; // preserve per-node view on errors
            }

            SelectResult parsed = parseSelectResult(raw);
            if (parsed == null) {
                return null; // fallback if we can't understand the shape
            }

            for (String h : parsed.headers) {
                if (!columnOrder.contains(h)) {
                    columnOrder.add(h);
                }
            }

            if (title == null && parsed.title != null) {
                title = parsed.title;
            }

            for (String row : parsed.rows) {
                String[] values = row.split(",", -1);
                Map<String, String> valueMap = new LinkedHashMap<>();
                for (int i = 0; i < Math.min(parsed.headers.size(), values.length); i++) {
                    valueMap.put(parsed.headers.get(i), values[i].trim());
                }
                List<String> ordered = new ArrayList<>();
                // Don't add node prefix for fragmentation transparency
                for (String col : columnOrder) {
                    ordered.add(valueMap.getOrDefault(col, ""));
                }
                mergedRows.add(String.join(",", ordered));
            }
            perNodeCounts.put(nodeId, parsed.rows.size());
        }

        if (columnOrder.isEmpty()) {
            return null;
        }

        String header = String.join(",", columnOrder);
        StringBuilder sb = new StringBuilder();
        sb.append(formatTitle(title)).append("\n");
        sb.append(header).append("\n");
        sb.append("-".repeat(header.length())).append("\n");
        for (String row : mergedRows) {
            sb.append(row).append("\n");
        }
        sb.append("Total rows: ").append(mergedRows.size());
        // Don't show per-node counts for fragmentation transparency
        
        return sb.toString().trim();
    }

    private String formatPerNode(Map<String, String> perNodeResults) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : perNodeResults.entrySet()) {
            sb.append(entry.getValue()).append("\n");
        }
        return sb.toString().trim();
    }

    private String formatTitle(String title) {
        if (title == null) {
            return "=== Aggregated Results ===";
        }
        String trimmed = title.trim();
        if (trimmed.startsWith("===") && trimmed.endsWith("===")) {
            String inner = trimmed.substring(3, trimmed.length() - 3).trim();
            return "=== " + inner + " (merged) ===";
        }
        return trimmed + " (merged)";
    }

    private SelectResult parseSelectResult(String raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }

        String[] lines = raw.split("\\R");
        String title = null;
        List<String> headers = new ArrayList<>();
        List<String> rows = new ArrayList<>();
        boolean inRows = false;

        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (trimmed.startsWith("===")) {
                if (title == null) {
                    title = trimmed;
                }
                continue;
            }
            if (headers.isEmpty()) {
                for (String h : trimmed.split(",")) {
                    String col = h.trim();
                    if (!col.isEmpty()) {
                        headers.add(col);
                    }
                }
                continue;
            }
            if (trimmed.startsWith("---")) {
                inRows = true;
                continue;
            }
            String lower = trimmed.toLowerCase();
            if (lower.startsWith("total rows") || lower.endsWith("row(s) found")) {
                break;
            }
            if (inRows) {
                rows.add(trimmed);
            }
        }

        if (headers.isEmpty()) {
            return null;
        }
        return new SelectResult(title, headers, rows);
    }

    private static class SelectResult {
        private final String title;
        private final List<String> headers;
        private final List<String> rows;

        private SelectResult(String title, List<String> headers, List<String> rows) {
            this.title = title;
            this.headers = headers;
            this.rows = rows;
        }
    }

    private String buildColumnSubset(List<String> requested, List<String> available) {
        if (requested.isEmpty() || available == null) {
            return "*";
        }
        List<String> cols = new ArrayList<>();
        cols.add("id");
        for (String col : requested) {
            if (available.contains(col)) {
                cols.add(col);
            }
        }
        return String.join(",", cols);
    }

    private String findSingleNodeForColumns(List<String> requested, Map<String, List<String>> nodeToColumns) {
        if (requested.isEmpty()) {
            return null;
        }
        String candidate = null;
        for (String col : requested) {
            String node = findNodeForColumn(col, nodeToColumns);
            if (node == null) {
                return null;
            }
            if (candidate == null) {
                candidate = node;
            } else if (!candidate.equals(node)) {
                return null;
            }
        }
        return candidate;
    }

    private String findNodeForColumn(String column, Map<String, List<String>> nodeToColumns) {
        for (Map.Entry<String, List<String>> entry : nodeToColumns.entrySet()) {
            for (String col : entry.getValue()) {
                if (col.equalsIgnoreCase(column)) {
                    return entry.getKey();
                }
            }
        }
        return null;
    }

    private String extractSetColumn(String sqlCommand) {
        int setIdx = sqlCommand.toUpperCase().indexOf("SET");
        if (setIdx < 0) return null;
        int whereIdx = sqlCommand.toUpperCase().indexOf("WHERE");
        String setPart = whereIdx > setIdx ? sqlCommand.substring(setIdx + 3, whereIdx) : sqlCommand.substring(setIdx + 3);
        String[] parts = setPart.split("=");
        if (parts.length != 2) return null;
        return parts[0].trim();
    }

    private String extractSetValue(String sqlCommand) {
        int setIdx = sqlCommand.toUpperCase().indexOf("SET");
        if (setIdx < 0) return null;
        int whereIdx = sqlCommand.toUpperCase().indexOf("WHERE");
        String setPart = whereIdx > setIdx ? sqlCommand.substring(setIdx + 3, whereIdx) : sqlCommand.substring(setIdx + 3);
        String[] parts = setPart.split("=");
        if (parts.length != 2) return null;
        return parts[1].trim();
    }

    private long nextVerticalId(String database, String tableName) {
        String key = database + "." + tableName;
        return verticalIdCounters.computeIfAbsent(key, k -> new AtomicLong(0)).incrementAndGet();
    }

    private long nextHorizontalId(String database, String tableName) {
        String key = database + "." + tableName;
        return horizontalIdCounters.computeIfAbsent(key, k -> new AtomicLong(0)).incrementAndGet();
    }

    private static class HorizontalConfig {
        String shardColumn;
        Map<String, String> valueToNode;
        String error;
    }

    private static class VerticalConfig {
        Map<String, List<String>> nodeToColumns;
        String error;
    }
    
    /**
     * Updates catalog after table operations on slaves.
     * Note: Database operations are handled locally, not here.
     */
    private void updateCatalogFromCommand(String sqlCommand, String nodeId) {
        // Strip __SEQ: prefix if present
        String actualCommand = sqlCommand;
        if (actualCommand.startsWith("__SEQ:")) {
            int endIdx = actualCommand.indexOf("__ ");
            if (endIdx > 0) {
                actualCommand = actualCommand.substring(endIdx + 3);
            }
        }
        
        // Strip __DB: prefix if present
        if (actualCommand.startsWith("__DB:")) {
            int endIdx = actualCommand.indexOf("__ ");
            if (endIdx > 0) {
                actualCommand = actualCommand.substring(endIdx + 3);
            }
        }
        
        String upperCommand = actualCommand.toUpperCase().trim();
        String currentDb = databaseManager.getCurrentDatabase();
        
        if (upperCommand.startsWith("CREATE TABLE")) {
            String[] parts = actualCommand.split(" ", 3);
            if (parts.length >= 3) {
                String tablePart = parts[2];
                int openParen = tablePart.indexOf('(');
                String tableName = openParen > 0 
                    ? tablePart.substring(0, openParen).trim()
                    : tablePart.trim();
                
                if (currentDb != null) {
                    // Register in database manager (but NOT in distributionMap - we use replicaMap instead)
                    databaseManager.registerTable(currentDb, tableName);
                    
                    // Default behavior: Replicate to ALL nodes
                    Collection<NodeRegistry.NodeInfo> allNodes = nodeRegistry.getAllNodes();
                    if (allNodes.size() > 1) {
                        for (NodeRegistry.NodeInfo slaveNode : allNodes) {
                            catalogManager.registerReplica(currentDb, tableName, slaveNode.getNodeId());
                            if (!slaveNode.getNodeId().equals(nodeId) && slaveNode.isHealthy()) {
                                try {
                                    HttpClientWrapper client = new HttpClientWrapper(slaveNode.getBaseUrl());
                                    client.executeSQL(sqlCommand);  // Send with context
                                    System.out.println("Replicated table " + tableName + " to " + slaveNode.getNodeId());
                                } catch (IOException e) {
                                    System.err.println("Warning: Failed to replicate CREATE TABLE to " + slaveNode.getNodeId() + ": " + e.getMessage());
                                }
                            }
                        }
                        System.out.println("Table " + tableName + " replicated to all " + allNodes.size() + " slave node(s)");
                    } else {
                        System.out.println("Table " + tableName + " created on single slave node (no replication - only 1 node available)");
                    }
                }
            }
        }
        
        else if (upperCommand.startsWith("DROP TABLE")) {
            String[] parts = actualCommand.split(" ", 3);
            if (parts.length >= 3) {
                String tableName = parts[2].trim();
                if (currentDb != null) {
                    catalogManager.removeTable(currentDb, tableName);
                    databaseManager.unregisterTable(currentDb, tableName);
                }
            }
        }
    }
    
    private static void showHelp() {
        System.out.println("\n=== Master Node DBMS Commands Help ===");
        System.out.println("Database Operations:");
        System.out.println("  SHOW DATABASES / SHOW DBS         - List all databases");
        System.out.println("  CREATE DATABASE <name>            - Create a new database");
        System.out.println("  CREATE DB <name>                  - Create a new database (alias)");
        System.out.println("  DELETE DATABASE <name>            - Delete a database");
        System.out.println("  DELETE DB <name>                  - Delete a database (alias)");
        System.out.println("  USE DATABASE <name>               - Select a database to use");
        System.out.println("  USE DB <name>                     - Select a database (alias)");
        
        System.out.println("\nTable Operations:");
        System.out.println("  SHOW TABLES                       - List all tables in current database");
        System.out.println("  CREATE TABLE <name> (col1, col2)  - Create a new table");
        System.out.println("  DROP TABLE <name>                 - Delete a table");
        System.out.println("  TRUNCATE TABLE <name>             - Remove all data from table");
        
        System.out.println("\nData Operations:");
        System.out.println("  INSERT INTO <table> VALUES (val1, val2) - Insert data");
        System.out.println("  SELECT * FROM <table>                    - Select all data");
        System.out.println("  SELECT col1, col2 FROM <table> WHERE col=value - Select specific data");
        System.out.println("  UPDATE <table> SET col=val WHERE col=val - Update data");
        System.out.println("  DELETE FROM <table> WHERE col=val        - Delete data");
        
        System.out.println("\nAdmin/Debug:");
        System.out.println("  SHOW WAL <table>                  - Show write-ahead log for table");
        System.out.println("  SHOW SYNC                         - Show node sync status");
        System.out.println("  SYNC NODE <nodeId>                - Recover out-of-sync node with WAL");
        
        System.out.println("\nGeneral:");
        System.out.println("  h                                 - Show this help");
        System.out.println("  q                                 - Exit terminal");
        System.out.println("=================================");
    }
    
    public NodeRegistry getNodeRegistry() {
        return nodeRegistry;
    }
    
    public CatalogManager getCatalogManager() {
        return catalogManager;
    }
    
    public void registerSlaveNode(String nodeId, String host, int port) {
        nodeRegistry.registerNode(nodeId, host, port);
        System.out.println("Registered slave node: " + nodeId + " at " + host + ":" + port);
    }
    
    private void startHttpServer() {
        try {
            InetSocketAddress address = new InetSocketAddress("0.0.0.0", DEFAULT_API_PORT);
            httpServer = HttpServer.create(address, 0);
            httpServer.createContext("/execute", new MasterExecuteHandler(this));
            httpServer.setExecutor(null);
            httpServer.start();
            
            // Verify server is actually running
            if (httpServer != null) {
                System.out.println("Master HTTP API Server started on port " + DEFAULT_API_PORT);
                System.out.println("Listening on: " + httpServer.getAddress());
                System.out.println("Python clients can POST to: http://localhost:" + DEFAULT_API_PORT + "/execute");
            } else {
                System.err.println("ERROR: HTTP server is null after start()");
            }
            
        } catch (IOException e) {
            System.err.println("ERROR: Failed to start HTTP API server: " + e.getMessage());
            e.printStackTrace();
        } catch (Exception e) {
            System.err.println("ERROR: Unexpected error starting HTTP API server: " + e.getMessage());
            e.printStackTrace();
        }
    }
    
    public void stopHttpServer() {
        if (httpServer != null) {
            httpServer.stop(0);
            System.out.println("Master HTTP API Server stopped");
        }
    }

    /**
     * Prints a simple NEMO banner on startup.
     */
    private void printBanner() {
        String[] art = new String[]{
            "================================================================================",
            "",
            "      _   __   ________  ___   ____ ",
            "     / | / /  / ____/  |/  /  / __ \\",
            "    /  |/ /  / __/ / /|_/ /  / / / /",
            "   / /|  /  / /___ / /  / /  / /_/ / ",
            "  /_/ |_/  /_____//_/  /_/   \\____/  ",
            "",
            "                                .            ",
            "                        \\_____ )\\_____        ",
            "                        /--v____ __`<         ",
            "                                )/           ",
            "",
            "================================================================================"
            };
        for (String line : art) {
            System.out.println(line);
        }
    }
}

