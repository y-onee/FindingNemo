# Replication Architecture - Implementation Details

## Overview

This document describes the current implementation of table replication in the Master/Slave distributed DBMS system. The implementation provides synchronous replication across multiple slave nodes with persistent configuration storage.

## Storage Architecture

### New Data Distribution Model

```
┌──────────────────────────────────────────────────────────────────┐
│                       MASTER NODE                                │
│                                                                  │
│   ./master_data/databases/                                       │
│   ├── testdb/                    ← Database = directory          │
│   │   ├── _metadata.txt          ← Creation time, etc.           │
│   │   └── _tables.txt            ← List of tables in this DB     │
│   └── anotherdb/                                                 │
│       ├── _metadata.txt                                          │
│       └── _tables.txt                                            │
│                                                                  │
│   Stores: Database metadata ONLY (no table data)                 │
└──────────────────────────────────────────────────────────────────┘
                              │
                   SQL commands with context
                   __DB:testdb__ CREATE TABLE users (...)
                              │
                              ▼
┌──────────────────────────────────────────────────────────────────┐
│                       SLAVE NODE(S)                              │
│                                                                  │
│   ./slave_data/tables/                                           │
│   ├── testdb/                    ← Database = directory          │
│   │   ├── users.csv              ← Table = CSV file              │
│   │   └── products.csv                                           │
│   └── anotherdb/                                                 │
│       └── items.csv                                              │
│                                                                  │
│   Stores: Table data ONLY (actual CSV files)                     │
└──────────────────────────────────────────────────────────────────┘
```

### Key Principle
- **Master owns databases** - All database-level operations (CREATE/DELETE/USE DATABASE, SHOW DATABASES) are handled locally on Master
- **Slaves own table data** - All table operations (CREATE TABLE, INSERT, SELECT, etc.) are forwarded to Slaves with database context

## Architecture Components

### 1. Core Components

#### DatabaseManager (`main.master.DatabaseManager`) - NEW
- **Purpose:** Manages databases locally on Master
- **Storage:** `./master_data/databases/`
- **Key Features:**
  - CREATE/DELETE/USE DATABASE operations
  - Tracks which tables belong to each database
  - Persists database metadata to disk
- **Data Structures:**
  - `databases`: Set of database names
  - `currentDatabase`: Currently selected database

#### CatalogManager (`main.master.CatalogManager`)
- **Purpose:** Manages catalog of tables and their distribution across Slaves
- **Key Features:**
  - Tracks table-to-node mappings
  - Manages replica lists per table
  - Auto-persists replication metadata on changes
- **Data Structures:**
  - `distributionMap`: Maps `database.table` → `DistributionInfo` (primary node)
  - `replicaMap`: Maps `database.table` → `List<String>` (replica node IDs)

#### NodeRegistry (`main.master.NodeRegistry`)
- **Purpose:** Manages slave node connection information and health
- **Key Features:**
  - Tracks node host/port information
  - Performs health checks
  - Provides node lookup by ID

#### Master (`main.master.Master`)
- **Purpose:** Main coordinator that routes queries to appropriate slave nodes
- **Key Features:**
  - **Database operations handled locally** via DatabaseManager
  - **Table operations forwarded to Slaves** with database context prefix
  - Query routing based on operation type (read/write)
  - Replica-aware query distribution
  - Loads persistent configurations on startup
  - **Auto-replication:** Automatically registers replicas when tables matching auto-replicate list are created

### 2. Persistence Components

#### NodePersistence (`main.master.NodePersistence`)
- **Purpose:** Handles persistent storage of slave node registrations
- **Storage File:** `gdc_nodes.txt`
- **Format:** Human-readable text file
  ```
  # Master Node - Slave Registry
  # Format: nodeId host port
  Slave1 192.168.1.102 8080
  Slave2 192.168.1.101 8081
  ```
- **Methods:**
  - `loadNodes()`: Loads nodes from file
  - `saveNodes()`: Saves nodes to file
  - `addNode()`: Adds/updates a node
  - `removeNode()`: Removes a node

#### ReplicationPersistence (`main.master.ReplicationPersistence`)
- **Purpose:** Handles persistent storage of replication metadata
- **Storage File:** `gdc_replication.yaml`
- **Format:** YAML-like human-readable file
  ```yaml
  # GDC Replication Configuration
  # Auto-replication table names
  _auto_replicate_tables:
    - products
    - orders
  
  # Manual replication configs
  db1.users:
    replicas: [Slave1, Slave2, Slave3]
  ```
- **Methods:**
  - `loadReplication()`: Loads replication config from file
  - `saveReplication()`: Saves replication config to file
  - `addReplica()`: Adds replica for a table
  - `removeReplica()`: Removes replica for a table
  - `getReplicas()`: Gets replicas for a table
  - `loadAutoReplicateTables()`: Loads list of table names for auto-replication
  - `shouldAutoReplicate()`: Checks if a table name should be auto-replicated

### 3. Package Structure

```
main/
├── Main.java                    # Legacy direct access
├── master/                      # Master Node (GDC)
│   ├── Master.java             # Main coordinator class
│   ├── DatabaseManager.java    # NEW: Local database management
│   ├── CatalogManager.java     # Table distribution catalog
│   ├── NodeRegistry.java       # Slave node management
│   ├── NodePersistence.java    # Node config persistence
│   ├── ReplicationPersistence.java
│   └── handlers/
│       └── MasterExecuteHandler.java
├── slave/                       # Slave Nodes (table storage only)
│   ├── SlaveServer.java        # HTTP server for SQL execution
│   ├── SlaveClient.java        # Direct CLI access
│   └── handlers/
│       ├── ExecuteHandler.java
│       └── HealthHandler.java
└── shared/                      # Common functionality
    ├── network/
    │   ├── HttpClientWrapper.java
    │   ├── HttpUtils.java
    │   └── JsonUtils.java
    ├── auth/
    │   ├── Authenticator.java
    │   ├── Authentication.java
    │   └── Logging.java
    ├── database/
    │   ├── Query.java          # Table operations (used by Slaves)
    │   ├── SQLExecutor.java    # Parses DB context from Master
    │   └── Indexing.java
    ├── transaction/
    │   ├── TransactionManager.java
    │   ├── LockManager.java
    │   └── UserSessionManager.java
    └── audit/
        └── AuditQuery.java
```

### Data Storage Locations

```
Project Root/
├── master_data/                 # Master's local storage
│   └── databases/
│       ├── testdb/
│       │   ├── _metadata.txt   # Database creation info
│       │   └── _tables.txt     # Tables list
│       └── ...
├── slave_data/                  # Slave's table storage
│   └── tables/
│       ├── testdb/
│       │   ├── users.csv       # Table data
│       │   └── products.csv
│       └── ...
├── gdc_nodes.txt               # Slave node registry
└── gdc_replication.yaml        # Replication config
```

## Query Routing Flow

### Database Operations (CREATE/DELETE/USE DATABASE, SHOW DATABASES)

```
1. User sends database command (e.g., CREATE DATABASE testdb)
2. Master.routeQuery() detects database operation
3. DatabaseManager handles operation locally on Master
4. Returns result immediately (no Slave involvement)
```

**Implementation Details:**
- Databases are created as directories in `./master_data/databases/`
- No table data stored on Master
- When USE DATABASE is called, context is tracked for subsequent table operations
- DELETE DATABASE notifies all Slaves to clean up table data

### Table Write Operations (INSERT, UPDATE, DELETE, CREATE TABLE, DROP TABLE, TRUNCATE)

```
1. User sends SQL command
2. Master.routeQuery() detects table operation
3. Prepend database context: __DB:testdb__ ORIGINAL_COMMAND
4. Extract table name from SQL
5. CatalogManager.getReplicasForTable() returns all replica nodes
6. Master.broadcastToReplicas() sends to all replicas sequentially
7. Slave parses __DB:dbname__ prefix, sets context
8. Slave executes on ./slave_data/tables/{database}/{table}.csv
9. Return success if all succeed, warning if partial failure
```

**Implementation Details:**
- Sequential broadcast (one node at a time)
- Database context passed via command prefix
- Slaves create database subdirectories automatically
- Updates catalog on first successful write
- Continues with healthy replicas if some fail

### Table Read Operations (SELECT, SHOW TABLES)

```
1. User sends SQL command
2. Master.routeQuery() detects read operation
3. Prepend database context to command
4. CatalogManager.getReplicasForTable() returns all replica nodes
5. Master.routeToAnyReplica() picks first healthy replica
6. Slave parses context and executes query
7. If fails, automatically tries next healthy replica
8. Return result or error if all fail
```

**Implementation Details:**
- Load balancing across healthy replicas
- Automatic failover to next replica on failure
- Health checks performed before routing

## Startup Sequence

### Master Initialization

```
1. Create NodeRegistry, CatalogManager, DatabaseManager, Authenticator
2. DatabaseManager:
   - Creates ./master_data/databases/ if not exists
   - Loads existing databases from subdirectories
3. loadPersistentNodes():
   - Read gdc_nodes.txt
   - Register each node in NodeRegistry
   - Print loaded nodes
4. Register primary node (if no nodes loaded)
5. loadReplicationMetadata():
   - Read gdc_replication.yaml
   - Register replicas in CatalogManager
   - Print loaded replication configs
6. Check health of all nodes
7. Start HTTP API server (port 9000)
```

### Slave Initialization

```
1. Create HTTP server on specified port
2. Register handlers:
   - /execute - SQL execution with database context parsing
   - /health - Health check endpoint
3. SQLExecutor.parseDatabaseContext():
   - Parses __DB:dbname__ prefix from commands
   - Creates ./slave_data/tables/{database}/ if needed
   - Executes table operations only
```

### Example Startup Output

```
=== MASTER NODE ===
Master: Loaded 2 database(s): [testdb, anotherdb]
Loaded slave node: Slave1 at 192.168.1.102:8080
Loaded slave node: Slave2 at 192.168.1.101:8081
Loaded replication config: db1.users -> [Slave1, Slave2, Slave3]
Registered replica: db1.users on Slave[Slave1]
Registered replica: db1.users on Slave[Slave2]
Registered replica: db1.users on Slave[Slave3]
Master HTTP API Server started on port 9000
```

## Node Registration

### Via Menu Interface

**Menu Option 5: Register Slave Node**

```
User Input: "Slave2 192.168.1.102 8080"
↓
Parse: nodeId="Slave2", host="192.168.1.102", port=8080
↓
registerSlaveNode(nodeId, host, port) - Register in memory
↓
NodePersistence.addNode(nodeId, host, port) - Save to file
↓
Success message displayed
```

### Programmatic Registration

```java
master.registerSlaveNode("Slave2", "192.168.1.102", 8080);
```

## Replica Registration

### Automatic Replication (Auto-Replication)

When a table is created with a name matching the `_auto_replicate_tables` list:

**Flow:**
```
1. User executes: CREATE TABLE products (name, price)
2. Master.updateCatalogFromCommand() processes CREATE TABLE
3. Extract table name: "products"
4. ReplicationPersistence.shouldAutoReplicate("products") → true
5. Get all registered nodes from NodeRegistry
6. For each node (except primary):
   - CatalogManager.registerReplica() - Register in memory
   - Send CREATE TABLE command to replica node
   - Log success/failure
7. Register primary node as replica for consistency
8. CatalogManager.saveReplicationMetadata() - Save to file
9. Return success message
```

**Benefits:**
- No manual registration needed
- Tables automatically replicated to all nodes
- Configuration persists across restarts
- Works seamlessly with existing replication system

## Data Flow Diagrams

### Write Operation Flow

```
Client
  │
  ├─→ Master.routeQuery()
  │     │
  │     ├─→ isWriteOperation() → true
  │     ├─→ extractTableName() → "users"
  │     └─→ getReplicasForTable() → [Slave1, Slave2, Slave3]
  │
  └─→ broadcastToReplicas()
        │
        ├─→ Slave1: executeSQL() → Success
        ├─→ Slave2: executeSQL() → Success
        └─→ Slave3: executeSQL() → Success
        │
        └─→ Return: "Successfully replicated to 3 slave(s)"
```

### CREATE TABLE with Auto-Replication Flow

```
Client
  │
  ├─→ Master.routeQuery()
  │     │
  │     ├─→ isWriteOperation() → true
  │     ├─→ extractTableName() → "products"
  │     └─→ forwardToSlaveNode() → Slave1
  │
  └─→ updateCatalogFromCommand()
        │
        ├─→ Register table in catalog
        ├─→ ReplicationPersistence.shouldAutoReplicate("products") → true
        ├─→ Get all nodes: [Slave1, Slave2, Slave3]
        │
        ├─→ For each node:
        │     ├─→ CatalogManager.registerReplica()
        │     └─→ Send CREATE TABLE to replica node
        │
        └─→ Save replication metadata
              │
              └─→ Return: "Table products configured for replication to all slaves"
```

### Read Operation Flow

```
Client
  │
  ├─→ Master.routeQuery()
  │     │
  │     ├─→ isWriteOperation() → false
  │     ├─→ extractTableName() → "users"
  │     └─→ getReplicasForTable() → [Slave1, Slave2, Slave3]
  │
  └─→ routeToAnyReplica()
        │
        ├─→ Try Slave1: checkHealth() → Healthy
        │     └─→ executeSQL() → Success
        │           └─→ Return result
        │
        └─→ (If Slave1 fails, try Slave2, then Slave3)
```

## File Formats

### gdc_nodes.txt

```
# Master Node - Slave Registry
# Format: nodeId host port
# Example: Slave1 192.168.1.102 8080

Slave1 192.168.1.102 8080
Slave2 192.168.1.101 8081
Slave3 192.168.1.103 8082
```

**Parsing Rules:**
- Lines starting with `#` are comments
- Empty lines are ignored
- Format: `nodeId host port` (space-separated)
- Port must be a valid integer

### gdc_replication.yaml

```yaml
# GDC Replication Configuration
# Format: database.table: [replica nodes]

# Auto-replication table names
# Tables with these names will automatically be replicated to all nodes when created
_auto_replicate_tables:
  - products
  - orders
  - customers
  - inventory

# Manual replication configurations
db1.users:
  replicas: [Slave1, Slave2, Slave3]

testdb.products:
  replicas: [Slave1, Slave2]
```

**Parsing Rules:**
- Lines starting with `#` are comments
- Empty lines are ignored
- **Auto-replication section:**
  - `_auto_replicate_tables:` header (ends with colon)
  - Table names listed as `- tablename` (indented, one per line)
  - Table names are matched case-sensitively
- **Manual replication:**
  - Format: `database.table:` followed by `replicas: [node1, node2, ...]`
  - Node IDs must match registered nodes
- Both sections can coexist in the same file

## Error Handling

### Write Operation Failures

**Scenario:** Some replicas fail during write

```
broadcastToReplicas():
  ├─→ Slave1: Success ✓
  ├─→ Slave2: Failed ✗
  └─→ Slave3: Success ✓

Return: "WARNING: Partial replication. Success: Slave1, Slave3. Failures: Slave2: connection timeout"
```

**Behavior:**
- Operation continues with healthy replicas
- Warning message indicates partial success
- System degrades gracefully

### Read Operation Failures

**Scenario:** First replica fails, second succeeds

```
routeToAnyReplica():
  ├─→ Try Slave1: Failed (unhealthy)
  ├─→ Try Slave2: Success ✓
  └─→ Return result from Slave2
```

**Behavior:**
- Automatic failover to next replica
- Transparent to client
- Error only if all replicas fail

## API Methods

### Master Public API

```java
// Execute SQL (with replica awareness)
String executeSQL(String sqlCommand, String username)

// Register slave node
void registerSlaveNode(String nodeId, String host, int port)

// Get node registry
NodeRegistry getNodeRegistry()

// Get catalog manager
CatalogManager getCatalogManager()
```

### CatalogManager Public API

```java
// Replica management
void registerReplica(String database, String table, String nodeId)
List<String> getReplicasForTable(String database, String table)
void removeReplica(String database, String table, String nodeId)
boolean hasReplicas(String database, String table)

// Table management
void registerTable(String database, String table, String nodeId, DistributionType type)
DistributionInfo getDistributionInfo(String database, String table)
```

### ReplicationPersistence Public API

```java
// Replication metadata management
Map<String, List<String>> loadReplication()
void saveReplication(Map<String, List<String>> replication)
List<String> getReplicas(String database, String table)
void addReplica(String database, String table, String nodeId)
void removeReplica(String database, String table, String nodeId)

// Auto-replication management
Set<String> loadAutoReplicateTables()
boolean shouldAutoReplicate(String tableName)
```

## Current Limitations

1. **Synchronous Replication:**
   - Waits for all replicas to confirm writes
   - Slower but ensures consistency

2. **Sequential Broadcast:**
   - Writes sent one replica at a time
   - Not parallelized (can optimize later)

3. **No Conflict Resolution:**
   - Not needed for synchronous replication
   - All replicas receive same data

4. **Auto-Replication Limitations:**
   - Replicates to all registered nodes (cannot specify subset)
   - Table name matching is case-sensitive
   - Only applies to newly created tables

5. **No Replica Lag Monitoring:**
   - No tracking of replication delays
   - No metrics collection

## Future Enhancements

1. **Performance:**
   - Parallel broadcast for writes
   - Async replication option
   - Quorum-based writes (N/2+1)

2. **Features:**
   - CLI command for replica registration
   - Replica lag monitoring
   - Automatic replica recovery
   - Replication status dashboard
   - Per-table node selection for auto-replication

3. **Reliability:**
   - Replication retry logic
   - Conflict detection and resolution
   - Replica synchronization verification

## File Locations

**Configuration files** (project root):

```
findingnemo/
├── gdc_nodes.txt              # Slave node registrations
├── gdc_replication.yaml       # Replication metadata
├── users.csv                  # User credentials (existing)
└── ...
```

**Master data** (database metadata):

```
./master_data/databases/
├── testdb/
│   ├── _metadata.txt          # created=1701234567890
│   └── _tables.txt            # users\nproducts
└── anotherdb/
    ├── _metadata.txt
    └── _tables.txt
```

**Slave data** (table CSV files):

```
./slave_data/tables/
├── testdb/
│   ├── users.csv
│   └── products.csv
└── anotherdb/
    └── items.csv
```

## Summary

The current implementation provides:
- ✅ **Master owns databases** - metadata stored locally, no table data
- ✅ **Slaves own table data** - CSV files organized by database
- ✅ Synchronous replication across multiple slave nodes
- ✅ Persistent node and replica configuration
- ✅ Automatic failover for reads
- ✅ Graceful degradation for writes
- ✅ Health check integration
- ✅ Human-readable configuration files
- ✅ Menu-based node registration
- ✅ **Automatic replication for configured table names**
- ✅ **Clear Master/Slave architecture with separated concerns**

The system is production-ready for basic replication scenarios with room for performance optimizations and additional features in future iterations.
