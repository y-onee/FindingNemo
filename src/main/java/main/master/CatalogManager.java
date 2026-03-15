package main.master;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages the catalog of databases, tables, and their distribution across slave nodes.
 * Tracks which node holds which database/table fragments or replicas.
 * 
 * @author GDC Implementation
 * @version 1.0
 */
public class CatalogManager {
    
    /**
     * Represents distribution information for a database/table.
     */
    public static class DistributionInfo {
        private final String databaseName;
        private final String tableName;
        private final String nodeId;
        private final DistributionType type;
        
        public enum DistributionType {
            FULL,      // Entire table on this node
            FRAGMENT,  // Fragment of table on this node
            REPLICA    // Replica of table on this node
        }
        
        public DistributionInfo(String databaseName, String tableName, String nodeId, DistributionType type) {
            this.databaseName = databaseName;
            this.tableName = tableName;
            this.nodeId = nodeId;
            this.type = type;
        }
        
        public String getDatabaseName() {
            return databaseName;
        }
        
        public String getTableName() {
            return tableName;
        }
        
        public String getNodeId() {
            return nodeId;
        }
        
        public DistributionType getType() {
            return type;
        }
        
        @Override
        public String toString() {
            return String.format("%s.%s -> Slave[%s] (%s)", 
                databaseName, tableName, nodeId, type);
        }
    }
    
    private final Map<String, Set<String>> databaseCatalog = new ConcurrentHashMap<>();
    private final Map<String, DistributionInfo> distributionMap = new ConcurrentHashMap<>();
    private final Map<String, List<String>> replicaMap = new ConcurrentHashMap<>();
    private final Map<String, ShardMetadata> shardingMap = new ConcurrentHashMap<>();
    private final Map<String, List<String>> tableSchemas = new ConcurrentHashMap<>();

    public CatalogManager() {
        loadShardingMetadata();
    }

    /**
     * Represents sharding configuration for a table.
     */
    public static class ShardMetadata {
        public enum ShardType { NONE, HORIZONTAL, VERTICAL }

        private final ShardType type;
        private final String shardColumn;
        private final Map<String, String> valueToNode; // horizontal: value -> nodeId
        private final Map<String, List<String>> nodeToColumns; // vertical: nodeId -> columns
        private final List<String> columns; // original table columns (without implicit id)

        public ShardMetadata(ShardType type,
                             String shardColumn,
                             Map<String, String> valueToNode,
                             Map<String, List<String>> nodeToColumns,
                             List<String> columns) {
            this.type = type;
            this.shardColumn = shardColumn;
            this.valueToNode = valueToNode != null ? new HashMap<>(valueToNode) : null;
            this.nodeToColumns = nodeToColumns != null ? new HashMap<>(nodeToColumns) : null;
            this.columns = columns != null ? new ArrayList<>(columns) : Collections.emptyList();
        }

        public ShardType getType() {
            return type;
        }

        public String getShardColumn() {
            return shardColumn;
        }

        public Map<String, String> getValueToNode() {
            return valueToNode != null ? new HashMap<>(valueToNode) : Collections.emptyMap();
        }

        public Map<String, List<String>> getNodeToColumns() {
            return nodeToColumns != null ? new HashMap<>(nodeToColumns) : Collections.emptyMap();
        }

        public List<String> getColumns() {
            return new ArrayList<>(columns);
        }

        public Set<String> getParticipatingNodes() {
            Set<String> nodes = new HashSet<>();
            if (valueToNode != null) {
                nodes.addAll(valueToNode.values());
            }
            if (nodeToColumns != null) {
                nodes.addAll(nodeToColumns.keySet());
            }
            return nodes;
        }
    }
    
    /**
     * Registers a database in the catalog.
     */
    public void registerDatabase(String databaseName, String nodeId) {
        databaseCatalog.putIfAbsent(databaseName, ConcurrentHashMap.newKeySet());
        System.out.println("Registered database: " + databaseName + " on Slave[" + nodeId + "]");
    }
    
    /**
     * Registers a table in the catalog with its distribution info.
     */
    public void registerTable(String databaseName, String tableName, String nodeId, 
                              DistributionInfo.DistributionType type) {
        databaseCatalog.putIfAbsent(databaseName, ConcurrentHashMap.newKeySet());
        databaseCatalog.get(databaseName).add(tableName);
        
        String key = databaseName + "." + tableName;
        DistributionInfo distInfo = new DistributionInfo(databaseName, tableName, nodeId, type);
        distributionMap.put(key, distInfo);
        
    }

    /**
     * Registers table schema (column list without implicit id).
     */
    public void registerTableSchema(String databaseName, String tableName, List<String> columns) {
        String key = databaseName + "." + tableName;
        tableSchemas.put(key, new ArrayList<>(columns));
        persistShardingMetadata();
    }

    /**
     * Gets table schema (without implicit id). Returns empty list if unknown.
     */
    public List<String> getTableSchema(String databaseName, String tableName) {
        String key = databaseName + "." + tableName;
        return tableSchemas.getOrDefault(key, Collections.emptyList());
    }

    /**
     * Registers horizontal sharding metadata.
     */
    public void registerHorizontalShard(String databaseName,
                                        String tableName,
                                        String shardColumn,
                                        Map<String, String> valueToNode,
                                        List<String> columns) {
        String key = databaseName + "." + tableName;
        shardingMap.put(key, new ShardMetadata(
            ShardMetadata.ShardType.HORIZONTAL,
            shardColumn,
            valueToNode,
            null,
            columns
        ));
        persistShardingMetadata();
    }

    /**
     * Registers vertical sharding metadata.
     */
    public void registerVerticalShard(String databaseName,
                                      String tableName,
                                      Map<String, List<String>> nodeToColumns,
                                      List<String> columns) {
        String key = databaseName + "." + tableName;
        shardingMap.put(key, new ShardMetadata(
            ShardMetadata.ShardType.VERTICAL,
            null,
            null,
            nodeToColumns,
            columns
        ));
        persistShardingMetadata();
    }

    /**
     * Gets sharding metadata for a table, or null if not sharded.
     */
    public ShardMetadata getShardMetadata(String databaseName, String tableName) {
        String key = databaseName + "." + tableName;
        return shardingMap.get(key);
    }
    
    /**
     * Gets the node ID that holds a specific database.
     */
    public String getNodeForDatabase(String databaseName) {
        DistributionInfo distInfo = distributionMap.values().stream()
            .filter(d -> d.getDatabaseName().equals(databaseName))
            .findFirst()
            .orElse(null);
        
        if (distInfo != null) {
            return distInfo.getNodeId();
        }
        
        if (databaseCatalog.containsKey(databaseName)) {
            return "Node1";
        }
        
        return null;
    }
    
    /**
     * Gets the node ID that holds a specific table.
     */
    public String getNodeForTable(String databaseName, String tableName) {
        String key = databaseName + "." + tableName;
        DistributionInfo distInfo = distributionMap.get(key);
        
        if (distInfo != null) {
            return distInfo.getNodeId();
        }
        
        // Don't fall back to database node - let caller handle routing
        // Tables without explicit distribution (sharding/fragmentation) should broadcast to replicas
        return null;
    }
    
    /**
     * Removes a database from the catalog.
     */
    public void removeDatabase(String databaseName) {
        databaseCatalog.remove(databaseName);
        distributionMap.entrySet().removeIf(e -> e.getKey().startsWith(databaseName + "."));
        shardingMap.keySet().removeIf(k -> k.startsWith(databaseName + "."));
        tableSchemas.keySet().removeIf(k -> k.startsWith(databaseName + "."));
        persistShardingMetadata();
        System.out.println("Removed database from catalog: " + databaseName);
    }
    
    /**
     * Removes a table from the catalog.
     */
    public void removeTable(String databaseName, String tableName) {
        Set<String> tables = databaseCatalog.get(databaseName);
        if (tables != null) {
            tables.remove(tableName);
        }
        
        String key = databaseName + "." + tableName;
        distributionMap.remove(key);
        shardingMap.remove(key);
        tableSchemas.remove(key);
        persistShardingMetadata();
        System.out.println("Removed table from catalog: " + databaseName + "." + tableName);
    }
    
    /**
     * Lists all databases in the catalog.
     */
    public Set<String> listDatabases() {
        return new HashSet<>(databaseCatalog.keySet());
    }
    
    /**
     * Lists all tables in a database.
     */
    public Set<String> listTables(String databaseName) {
        Set<String> tables = databaseCatalog.get(databaseName);
        return tables != null ? new HashSet<>(tables) : Collections.emptySet();
    }
    
    /**
     * Gets distribution information for a table.
     */
    public DistributionInfo getDistributionInfo(String databaseName, String tableName) {
        String key = databaseName + "." + tableName;
        return distributionMap.get(key);
    }

    /**
     * Returns list of WAL fragment table keys for this table.
     * Non-sharded tables return a single entry with the original table name.
     * Horizontal shards: table__<nodeId>_<value>
     * Vertical shards:   table__<nodeId>
     */
    public List<String> getWalFragments(String databaseName, String tableName) {
        List<String> fragments = new ArrayList<>();
        String baseKey = databaseName + "." + tableName;
        ShardMetadata meta = shardingMap.get(baseKey);
        if (meta == null || meta.getType() == ShardMetadata.ShardType.NONE) {
            fragments.add(tableName);
            return fragments;
        }

        if (meta.getType() == ShardMetadata.ShardType.HORIZONTAL) {
            for (Map.Entry<String, String> entry : meta.getValueToNode().entrySet()) {
                String fragmentId = entry.getValue() + "_" + entry.getKey();
                fragments.add(tableName + "__" + fragmentId);
            }
        } else if (meta.getType() == ShardMetadata.ShardType.VERTICAL) {
            for (String nodeId : meta.getParticipatingNodes()) {
                fragments.add(tableName + "__" + nodeId);
            }
        }
        return fragments;
    }

    /**
     * Saves sharding metadata to disk.
     */
    private void persistShardingMetadata() {
        ShardingPersistence.saveSharding(shardingMap);
    }

    /**
     * Loads sharding metadata from disk on startup.
     */
    private void loadShardingMetadata() {
        Map<String, ShardingPersistence.ShardRecord> records = ShardingPersistence.loadSharding();
        for (Map.Entry<String, ShardingPersistence.ShardRecord> entry : records.entrySet()) {
            String key = entry.getKey();
            ShardingPersistence.ShardRecord r = entry.getValue();
            if (key == null || r == null || r.type == null) {
                continue;
            }
            String[] parts = key.split("\\.");
            if (parts.length != 2) {
                continue;
            }
            String db = parts[0];
            String table = parts[1];
            databaseCatalog.putIfAbsent(db, ConcurrentHashMap.newKeySet());
            databaseCatalog.get(db).add(table);
            if (r.columns != null) {
                tableSchemas.put(key, new ArrayList<>(r.columns));
            }

            if ("HORIZONTAL".equalsIgnoreCase(r.type)) {
                shardingMap.put(key, new ShardMetadata(
                    ShardMetadata.ShardType.HORIZONTAL,
                    r.shardColumn,
                    r.valueToNode != null ? new HashMap<>(r.valueToNode) : null,
                    null,
                    r.columns != null ? new ArrayList<>(r.columns) : new ArrayList<>()
                ));
                if (r.valueToNode != null && !r.valueToNode.isEmpty()) {
                    String nodeId = r.valueToNode.values().iterator().next();
                    distributionMap.putIfAbsent(key, new DistributionInfo(db, table, nodeId, DistributionInfo.DistributionType.FRAGMENT));
                }
            } else if ("VERTICAL".equalsIgnoreCase(r.type)) {
                shardingMap.put(key, new ShardMetadata(
                    ShardMetadata.ShardType.VERTICAL,
                    null,
                    null,
                    r.nodeToColumns != null ? new HashMap<>(r.nodeToColumns) : null,
                    r.columns != null ? new ArrayList<>(r.columns) : new ArrayList<>()
                ));
                if (r.nodeToColumns != null && !r.nodeToColumns.isEmpty()) {
                    String nodeId = r.nodeToColumns.keySet().iterator().next();
                    distributionMap.putIfAbsent(key, new DistributionInfo(db, table, nodeId, DistributionInfo.DistributionType.FRAGMENT));
                }
            }
        }
    }
    
    /**
     * Checks if a database exists in the catalog.
     */
    public boolean databaseExists(String databaseName) {
        return databaseCatalog.containsKey(databaseName);
    }
    
    /**
     * Checks if a table exists in the catalog.
     */
    public boolean tableExists(String databaseName, String tableName) {
        Set<String> tables = databaseCatalog.get(databaseName);
        return tables != null && tables.contains(tableName);
    }
    
    /**
     * Registers a replica node for a table.
     */
    public void registerReplica(String databaseName, String tableName, String nodeId) {
        String key = databaseName + "." + tableName;
        replicaMap.putIfAbsent(key, Collections.synchronizedList(new ArrayList<>()));
        
        List<String> replicas = replicaMap.get(key);
        if (!replicas.contains(nodeId)) {
            replicas.add(nodeId);
            System.out.println("Registered replica: " + databaseName + "." + tableName + " on Slave[" + nodeId + "]");
            
            saveReplicationMetadata();
        }
    }
    
    /**
     * Saves replication metadata to persistent storage.
     */
    private void saveReplicationMetadata() {
        Map<String, List<String>> replication = new HashMap<>();
        for (Map.Entry<String, List<String>> entry : replicaMap.entrySet()) {
            replication.put(entry.getKey(), new ArrayList<>(entry.getValue()));
        }
        ReplicationPersistence.saveReplication(replication);
    }
    
    /**
     * Gets all replica node IDs for a table.
     */
    public List<String> getReplicasForTable(String databaseName, String tableName) {
        String key = databaseName + "." + tableName;
        List<String> replicas = replicaMap.get(key);
        
        if (replicas == null || replicas.isEmpty()) {
            DistributionInfo distInfo = distributionMap.get(key);
            if (distInfo != null) {
                return Collections.singletonList(distInfo.getNodeId());
            }
            return Collections.emptyList();
        }
        
        DistributionInfo distInfo = distributionMap.get(key);
        List<String> allNodes = new ArrayList<>(replicas);
        if (distInfo != null && !allNodes.contains(distInfo.getNodeId())) {
            allNodes.add(0, distInfo.getNodeId());
        }
        
        return allNodes;
    }
    
    /**
     * Removes a replica node for a table.
     */
    public void removeReplica(String databaseName, String tableName, String nodeId) {
        String key = databaseName + "." + tableName;
        List<String> replicas = replicaMap.get(key);
        if (replicas != null) {
            replicas.remove(nodeId);
            System.out.println("Removed replica: " + databaseName + "." + tableName + " from Slave[" + nodeId + "]");
            
            saveReplicationMetadata();
        }
    }
    
    /**
     * Checks if a table has replicas configured.
     */
    public boolean hasReplicas(String databaseName, String tableName) {
        String key = databaseName + "." + tableName;
        List<String> replicas = replicaMap.get(key);
        return replicas != null && !replicas.isEmpty();
    }
}

