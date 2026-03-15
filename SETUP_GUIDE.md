# Setup Guide - Distributed DBMS with Master/Slave Architecture

## Prerequisites

1. **Java 21+** (JDK)
   ```bash
   java -version  # Should show version 21 or higher
   ```

2. **Maven 3.6+**
   ```bash
   mvn -version  # Should show version 3.6 or higher
   ```

3. **Git** (for cloning repository)

---

## Setup Steps

### 1. Clone/Get the Repository
```bash
git clone <repository-url>
cd findingnemo
```

### 2. Build the Project
```bash
# Option A: Use the build script (recommended)
chmod +x build-jar.sh
./build-jar.sh

# Option B: Use Maven directly
mvn clean package -DskipTests
```

This creates `target/dbms-test.jar` (fat JAR with all dependencies).

### 3. Data Directories (Auto-Created)

The system automatically creates data directories on startup:

```
./master_data/databases/   # Master stores database metadata
./slave_data/tables/       # Slaves store table CSV files
```

**Storage Architecture:**
- **Master:** Owns databases (metadata only, no table data)
- **Slaves:** Own table data (CSV files organized by database)

### 4. Start Slave Node Server
```bash
# Terminal 1: Start slave node (default port 8080)
java -cp target/dbms-test.jar main.slave.SlaveServer

# Or specify custom port
java -cp target/dbms-test.jar main.slave.SlaveServer 8080
```

**Expected output:**
```
=== SLAVE NODE SERVER ===
Slave Node Server (REST API) started on port 8080
Endpoints:
  POST http://localhost:8080/execute
  GET  http://localhost:8080/health
```

### 5. Start Master Node
```bash
# Terminal 2: Start Master (front door for clients)
java -cp target/dbms-test.jar main.master.Master
```

**Expected output:**
```
=== Master Node (Global Data Coordinator) ===
1. Log in
2. Sign Up
...
```

### 6. Verify Setup

**Test Slave Node Health:**
```bash
curl http://localhost:8080/health
```

**Test Master → Slave Node Communication:**
1. Start Master
2. Choose option `4` to show slave node status
3. Should show: `Slave[Slave1] localhost:8080 [HEALTHY]`

---

## Running the System

### Architecture Flow
```
┌───────────────────────────────────────────────────────────────────┐
│                         MASTER NODE                               │
│  ./master_data/databases/                                         │
│  - Database metadata                                              │
│  - Handles: CREATE/DELETE/USE DATABASE, SHOW DATABASES            │
└───────────────────────────────────────────────────────────────────┘
                              │
                   Table operations with context
                   __DB:testdb__ CREATE TABLE ...
                              │
                              ▼
┌───────────────────────────────────────────────────────────────────┐
│                         SLAVE NODE(S)                             │
│  ./slave_data/tables/                                             │
│  - Table CSV files                                                │
│  - Handles: CREATE TABLE, INSERT, SELECT, UPDATE, DELETE          │
└───────────────────────────────────────────────────────────────────┘
```

### Usage Example

1. **Start Slave Node** (Terminal 1)
   ```bash
   java -cp target/dbms-test.jar main.slave.SlaveServer
   ```

2. **Start Master** (Terminal 2)
   ```bash
   java -cp target/dbms-test.jar main.master.Master
   ```

3. **Use Master Terminal**
   - Choose option `1` to log in (or `2` to sign up)
   - Enter SQL commands:
     ```sql
     SHOW DATABASES              -- Handled by Master
     CREATE DATABASE testdb      -- Handled by Master
     USE DATABASE testdb         -- Handled by Master
     CREATE TABLE users (name, email)   -- Forwarded to Slave
     INSERT INTO users VALUES (John, john@example.com)
     SELECT * FROM users
     ```

---

## Quick Reference

### JAR File Location
- **Built JAR:** `target/dbms-test.jar`
- **Copied to root:** `dbms-test.jar` (if using build script)

### Main Classes
- **Slave Node Server:** `main.slave.SlaveServer`
- **Master Node:** `main.master.Master`
- **Legacy Client:** `main.Main` (direct node access, not recommended)

### Package Structure
```
main/
├── Main.java              # Legacy direct access
├── master/                # Master Node (GDC) - owns DATABASES
│   ├── Master.java       # Main coordinator
│   ├── DatabaseManager.java  # NEW: Local database management
│   ├── CatalogManager.java   # Table distribution catalog
│   ├── NodeRegistry.java
│   ├── NodePersistence.java
│   ├── ReplicationPersistence.java
│   └── handlers/
│       └── MasterExecuteHandler.java
├── slave/                 # Slave Nodes - owns TABLE DATA
│   ├── SlaveServer.java  # HTTP server
│   ├── SlaveClient.java  # Direct CLI access
│   └── handlers/
│       ├── ExecuteHandler.java
│       └── HealthHandler.java
└── shared/                # Common functionality
    ├── network/           # HTTP client/utilities
    ├── auth/              # Authentication
    ├── database/          # SQL execution engine (parses DB context)
    ├── transaction/       # Transaction/locking
    └── audit/             # Audit logging
```

### Default Ports
- **Slave Node:** 8080
- **Master HTTP API:** 9000

### Data Storage
```
./master_data/databases/      # Database metadata (Master)
  └── testdb/
      ├── _metadata.txt
      └── _tables.txt
      
./slave_data/tables/          # Table CSV files (Slaves)
  └── testdb/
      ├── users.csv
      └── products.csv

./gdc_nodes.txt               # Slave registry (Master)
./gdc_replication.yaml        # Replication config (Master)
```

### Key Files
- `pom.xml` - Maven configuration
- `build-jar.sh` - Build script
- `src/main/java/main/master/DatabaseManager.java` - Master database management
- `src/main/java/main/shared/database/Query.java` - Slave table storage (line 25)

---

## Troubleshooting

### Issue: "No slave nodes available"
- **Solution:** Ensure SlaveServer is running before starting Master

### Issue: "No database selected"
- **Solution:** Use `USE DATABASE <name>` before table operations

### Issue: Port already in use
- **Solution:** Use different port: `java -cp target/dbms-test.jar main.slave.SlaveServer 8081`

### Issue: Java version mismatch
- **Solution:** Ensure Java 21+ is installed and active: `java -version`

### Issue: "Database operations are managed by Master"
- **Solution:** This error appears if trying database ops directly on Slave. Connect to Master instead.

---

## Team Distribution

### Option 1: Share Repository
```bash
git push origin main
# Team members: git pull
```

### Option 2: Share JAR File
```bash
# Build JAR
./build-jar.sh

# Transfer to team member
scp dbms-test.jar user@remote:/path/to/destination/
```

### Option 3: Share Source Code
```bash
# Create archive
tar -czf findingnemo.tar.gz src/ pom.xml build-jar.sh data/

# Team member extracts and builds
tar -xzf findingnemo.tar.gz
./build-jar.sh
```

---

## Next Steps

- Configure multiple slave nodes (use Master menu option 5 to register additional nodes)
- Implement distribution logic (modify `CatalogManager` and `NodeRegistry`)
- Add node discovery mechanisms
- Configure persistent catalog storage
