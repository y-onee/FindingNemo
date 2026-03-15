# Replication Usage Guide

## Overview

Replication has been implemented to allow tables to be replicated across multiple slave nodes for fault tolerance. Write operations are broadcast to all replicas, and read operations can use any healthy replica.

## Setup

### 1. Start Multiple Slave Nodes

**Terminal 1 - Slave Node 1:**
```bash
java -cp dbms-test.jar main.slave.SlaveServer 8080
```

**Terminal 2 - Slave Node 2:**
```bash
java -cp dbms-test.jar main.slave.SlaveServer 8081
```

**Terminal 3 - Slave Node 3:**
```bash
java -cp dbms-test.jar main.slave.SlaveServer 8082
```

### 2. Start Master with Multiple Nodes

```bash
java -cp dbms-test.jar main.master.Master localhost 8080
```

**Register nodes via menu:**
1. Choose option `5. Register Slave Node`
2. Enter: `Slave2 192.168.1.102 8081`
3. Node is registered and saved automatically

**Example:**
```
=== Master Node (Global Data Coordinator) ===
1. Log in
2. Sign Up
3. Forgot Password?
4. Show Slave Node Status
5. Register Slave Node
6. Exit
Choose an option: 5

=== Register Slave Node ===
Enter node information in format: <nodeId> <host> <port>
Example: Slave2 192.168.1.102 8080
Input: Slave2 192.168.1.102 8081
Successfully registered and saved slave node: Slave2 at 192.168.1.102:8081
```

**Note:** Nodes are automatically saved to `gdc_nodes.txt` and loaded on next Master startup.

### 3. Create Table and Register Replicas

#### Option A: Automatic Replication (Recommended)

**Configure auto-replication table names in `gdc_replication.yaml`:**
```yaml
_auto_replicate_tables:
  - products
  - orders
  - customers
  - inventory
```

**Create table with auto-replication:**
```
CREATE DATABASE testdb
USE DATABASE testdb
CREATE TABLE products (name, price)
```

When you create a table with a name listed in `_auto_replicate_tables`, it will **automatically be replicated to all registered slave nodes**. You'll see output like:
```
Table products configured for replication to all slaves
Auto-replicated table products to Slave2
Auto-replicated table products to Slave3
```

#### Option B: Manual Replica Registration

**Create table normally:**
```
CREATE DATABASE testdb
USE DATABASE testdb
CREATE TABLE users (name, email)
```

**Register replicas (programmatically via code):**
```java
master.registerTableReplica("testdb", "users", "Slave2");
master.registerTableReplica("testdb", "users", "Slave3");
```

**Note:** Replica configurations are automatically saved to `gdc_replication.yaml` and loaded on next Master startup.

## How It Works

### Write Operations (INSERT, UPDATE, DELETE)

When you perform a write operation on a replicated table:
- Master automatically detects it's a write operation
- Master finds all replica nodes for that table
- Master broadcasts the command to ALL replica nodes
- Returns success only if all replicas succeed
- Returns warning if some replicas fail (partial replication)

**Example:**
```
INSERT INTO users VALUES ('John', 'john@example.com')
```
This will be sent to Slave1, Slave2, and Slave3 (if all are replicas).

### Read Operations (SELECT, SHOW)

When you perform a read operation on a replicated table:
- Master automatically detects it's a read operation
- Master finds all replica nodes for that table
- Master picks the first healthy replica
- If that replica fails, automatically tries the next one
- Returns error only if all replicas fail

**Example:**
```
SELECT * FROM users
```
This will be sent to any one healthy replica (load balancing).

## Features

### Automatic Failover

If a replica node fails:
- **Reads:** Automatically try next healthy replica
- **Writes:** Continue with remaining healthy replicas, log warnings

### Health Checks

- Master checks node health before routing queries
- Unhealthy nodes are automatically skipped
- Health checks happen automatically during query routing

### Partial Replication Handling

If some replicas fail during a write:
- Operation continues with healthy replicas
- Warning message indicates which replicas succeeded/failed
- System degrades gracefully

## Persistent Storage

### Node Configuration: `gdc_nodes.txt`

Nodes are automatically saved to a human-readable file:

```
# Master Node - Slave Registry
# Format: nodeId host port
Slave1 192.168.1.102 8080
Slave2 192.168.1.101 8081
Slave3 192.168.1.103 8082
```

- **Auto-save:** Nodes registered via menu are saved automatically
- **Auto-load:** All nodes are loaded on Master startup
- **Location:** Project root directory

### Replication Configuration: `gdc_replication.yaml`

Replication metadata is automatically saved to a YAML-like file:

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

# Existing replication configurations (if any)
db1.users:
  replicas: [Slave1, Slave2, Slave3]

testdb.products:
  replicas: [Slave1, Slave2]
```

**Two Configuration Methods:**

1. **Auto-Replication (`_auto_replicate_tables`):**
   - List table names that should be automatically replicated to all nodes
   - When a table with a matching name is created, replicas are registered automatically
   - No manual registration needed

2. **Manual Replication (`database.table:` sections):**
   - Explicitly specify which tables are replicated to which nodes
   - More control over replication topology
   - Can specify different nodes for different tables

- **Auto-save:** Replicas registered (both auto and manual) are saved automatically
- **Auto-load:** All replication configs are loaded on Master startup
- **Location:** Project root directory

### Startup Behavior

On Master startup:
1. Loads all nodes from `gdc_nodes.txt`
2. Loads all replication configs from `gdc_replication.yaml`
3. Registers replicas automatically
4. Performs health checks on all nodes

**Example startup output:**
```
=== MASTER NODE (GDC) ===
Loaded slave node: Slave1 at 192.168.1.102:8080
Loaded slave node: Slave2 at 192.168.1.101:8081
Loaded replication config: db1.users -> [Slave1, Slave2, Slave3]
Registered replica: db1.users on Slave[Slave1]
Registered replica: db1.users on Slave[Slave2]
Registered replica: db1.users on Slave[Slave3]
Master HTTP API Server started on port 9000
```

## Example Workflow

### Workflow with Auto-Replication

```
1. Start 3 slave nodes (ports 8080, 8081, 8082)
2. Start Master connected to Slave1
3. Register Slave2 and Slave3 via menu (option 5) - automatically saved
4. Configure auto-replication in gdc_replication.yaml (add table names)
5. Create database and table with auto-replicated name:
   CREATE DATABASE testdb
   USE DATABASE testdb
   CREATE TABLE products (name, price)
   → Automatically replicated to all nodes!
6. Insert data → replicates to all 3 nodes
7. Stop Master and restart → nodes and replicas load automatically
8. Stop Slave2
9. Select data → still works (uses Slave1 or Slave3)
10. Insert data → replicates to Slave1 and Slave3 (Slave2 skipped)
```

### Workflow with Manual Replication

```
1. Start 3 slave nodes (ports 8080, 8081, 8082)
2. Start Master connected to Slave1
3. Register Slave2 and Slave3 via menu (option 5) - automatically saved
4. Create database and table
5. Register replicas for table (programmatically) - automatically saved
6. Insert data → replicates to all 3 nodes
7. Stop Master and restart → nodes and replicas load automatically
8. Stop Slave2
9. Select data → still works (uses Slave1 or Slave3)
10. Insert data → replicates to Slave1 and Slave3 (Slave2 skipped)
```

## API Methods

### CatalogManager

```java
// Register a replica for a table
void registerReplica(String database, String table, String nodeId)

// Get all replicas for a table
List<String> getReplicasForTable(String database, String table)

// Remove a replica
void removeReplica(String database, String table, String nodeId)

// Check if table has replicas
boolean hasReplicas(String database, String table)
```

### Master

```java
// Register additional slave node
void registerSlaveNode(String nodeId, String host, int port)

// Execute SQL command
String executeSQL(String sqlCommand, String username)
```

## Limitations (v1)

- Synchronous replication (waits for all replicas)
- Sequential broadcast (not parallelized)
- No conflict resolution (not needed for sync replication)
- No replica lag monitoring
- Auto-replication applies to all nodes (cannot specify subset of nodes per table)

## File Management

### Manual Editing

You can manually edit both configuration files:

**`gdc_nodes.txt`:**
- Add nodes: Add new line with `nodeId host port`
- Remove nodes: Delete the line or comment with `#`
- Format: `Slave4 192.168.1.104 8083`

**`gdc_replication.yaml`:**
- **Auto-replication:** Add table names under `_auto_replicate_tables:` section
  - Format: `- tablename` (one per line, indented)
  - Example: `- products`
- **Manual replication:** Add new section with `database.table:` and `replicas: [nodes]`
- **Remove replication:** Delete the section or remove table name from auto-replicate list
- Format: See examples above

**Note:** Changes to `_auto_replicate_tables` take effect immediately for new tables. Changes to manual replication configs take effect on next Master restart.

### File Locations

Both files are created in the **project root directory** (where you run Master from):
- `gdc_nodes.txt` - Node registrations
- `gdc_replication.yaml` - Replication metadata

## Future Enhancements

- Parallel broadcast for better performance
- Quorum-based writes (N/2+1 confirmations)
- Async replication option
- Automatic replica recovery
- Replica lag monitoring
- CLI command to register replicas (currently programmatic only)
- Per-table node selection for auto-replication (currently replicates to all nodes)
