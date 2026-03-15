# Server-Client Communication Testing Instructions

## Overview
These test files allow you to verify network communication between two VMs before refactoring the main application.

**Note:** This guide is specifically for VirtualBox Ubuntu VMs running on your local machine.

## Architecture

```
main/
├── master/     # Master Node (GDC) - coordinates queries
├── slave/      # Slave Nodes - execute SQL
└── shared/     # Common functionality
```

## Setup

### Prerequisites
- Two Ubuntu VMs in VirtualBox
- **Java Runtime Environment (JRE) on VMs** - Only needed to run JAR files (`sudo apt install default-jre`)
- **Java Development Kit (JDK) on host machine** - Needed to compile and create JAR file
- Network connectivity between VMs configured
- Port 8080 available (or change PORT constant)

### Step 1: VirtualBox Network Configuration

**Option A: NAT Network (Recommended for testing)**
1. In VirtualBox, go to File → Preferences → Network
2. Create a new NAT Network (e.g., `NatNetwork`)
3. Configure both VMs:
   - Right-click VM → Settings → Network
   - Adapter 1: Enable Network Adapter
   - Attached to: **NAT Network**
   - Select your NAT Network name
4. This allows VMs to communicate with each other

**Option B: Bridged Adapter**
1. Right-click VM → Settings → Network
2. Adapter 1: Enable Network Adapter
3. Attached to: **Bridged Adapter**
4. Name: Select your host network adapter
5. Both VMs will get IPs on your local network

**Option C: Host-Only Adapter**
1. File → Host Network Manager → Create
2. Configure both VMs to use Host-Only Adapter
3. VMs can communicate with each other but not with host network

### Step 2: Build JAR File on Host Machine

**On your host machine (where the source code is):**

**Option A: Using the build script (Easiest):**
```bash
cd /Users/harsh/Documents/Source_animeAi/findingnemo
./build-jar.sh
```

This will:
- Compile all Java files
- Create `dbms-test.jar` file
- Show transfer and run instructions

**Option B: Manual build:**

1. **Compile the project:**
   ```bash
   cd /Users/harsh/Documents/Source_animeAi/findingnemo
   mvn clean package -DskipTests
   ```

2. **Verify JAR was created:**
   ```bash
   ls -lh target/dbms-test.jar
   jar tf target/dbms-test.jar | head -20  # List contents
   ```

### Step 3: Transfer JAR File to VMs

**Option A: Using SCP (Recommended - Fastest)**

```bash
# Find VM IPs first (start VMs and check IPs)
# On VM1: hostname -I
# On VM2: hostname -I

# Transfer JAR to VM1 (Slave)
scp target/dbms-test.jar ubuntu@<VM1_IP>:/home/ubuntu/

# Transfer JAR to VM2 (Master)  
scp target/dbms-test.jar ubuntu@<VM2_IP>:/home/ubuntu/
```

**Option B: Using Shared Folder** (see original guide)

### Step 4: Install Java Runtime on VMs

**On both VMs (need Java 17 or higher):**

```bash
sudo apt update
sudo apt install default-jre
java -version  # Verify installation (must be 17+)
```

### Step 5: Find VM IP Addresses

**On VM1 (Slave):**
```bash
hostname -I
# Note this IP (e.g., 10.0.2.15 for NAT, or 192.168.x.x for Bridged)
```

**On VM2 (Master):**
```bash
hostname -I
```

## Running the Test

### On VM1 (Slave Node):
```bash
# Run Slave Server
java -cp dbms-test.jar main.slave.SlaveServer

# Or specify custom port:
java -cp dbms-test.jar main.slave.SlaveServer 8080
```

You should see:
```
=== SLAVE NODE SERVER ===
Slave Node Server (REST API) started on port 8080
Endpoints:
  POST http://localhost:8080/execute
  GET  http://localhost:8080/health
```

**Keep this terminal open** - the server is now waiting for connections.

### On VM2 (Master Node):
```bash
# Run Master (specify Slave IP and port)
java -cp dbms-test.jar main.master.Master <VM1_IP> 8080

# Example:
java -cp dbms-test.jar main.master.Master 10.0.2.15 8080
```

scp -P 2222 dbms-test.jar lab@127.0.0.1:/home/lab/nemo/ && scp -P 2223 dbms-test.jar lab@127.0.0.1:/home/lab/nemo/ && scp -P 2224 dbms-test.jar lab@127.0.0.1:/home/lab/nemo/ && scp -P 2225 dbms-test.jar lab@127.0.0.1:/home/lab/nemo/

You should see:
```
=== MASTER NODE (GDC) ===
Registered primary slave node: Slave1 at <IP>:8080
Master HTTP API Server started on port 9000
```

## Running GDC with Slave Node and Python Client

### Architecture Overview
```
Python Client (Host Machine) → Master VM (port 9000) → Slave Node VM (port 8080)
```

### Step 1: Start Slave Node VM

**On Slave Node VM (via SSH):**
```bash
# SSH into Slave Node VM
ssh -p 2223 lab@127.0.0.1  # Adjust port/IP as needed

# Start Slave Node Server
java -cp dbms-test.jar main.slave.SlaveServer
```

You should see:
```
=== SLAVE NODE SERVER ===
Slave Node Server (REST API) started on port 8080
Endpoints:
  POST http://localhost:8080/execute
  GET  http://localhost:8080/health
```

### Step 2: Start Master VM

**On Master VM (via SSH in a NEW terminal):**
```bash
# SSH with port forwarding for Python client access
ssh -p 2222 -L 9000:localhost:9000 lab@127.0.0.1

# Start Master (connect to Slave Node)
java -cp dbms-test.jar main.master.Master <SLAVE_NODE_IP> 8080

# Example:
java -cp dbms-test.jar main.master.Master 192.168.1.102 808
0
```

You should see:
```
=== MASTER NODE (GDC) ===
Registered primary slave node: Slave1 at <IP>:8080
Master HTTP API Server started on port 9000
Python clients can POST to: http://localhost:9000/execute
```

### Step 3: Run Python Client on Host Machine

**On Host Machine (NEW terminal):**
```bash
cd /Users/harsh/Documents/Source_animeAi/findingnemo
source venv/bin/activate
pip install -r requirements.txt
python python_client_example.py
```

### Quick Reference: Complete Setup

**Terminal 1 - Slave Node VM:**
```bash
ssh -p 2223 lab@127.0.0.1
java -cp dbms-test.jar main.slave.SlaveServer
```

**Terminal 2 - Master VM:**
```bash
ssh -p 2222 -L 9000:localhost:9000 lab@127.0.0.1
java -cp dbms-test.jar main.master.Master <SLAVE_NODE_IP> 8080
```

**Terminal 3 - Python Client (Host):**
```bash
cd /Users/harsh/Documents/Source_animeAi/findingnemo
source venv/bin/activate
python python_client_example.py
```

### Python Client Usage

Once connected, you can:

1. **Execute SQL commands:**
   ```
   SQL> USE DATABASE testdb
   SQL> SHOW TABLES
   SQL> SELECT * FROM users
   ```

2. **Bulk insert rows:**
   ```
   SQL> insert 100 into users
   ```

3. **Exit:**
   ```
   SQL> quit
   ```

## Testing Commands

Once connected, try these commands on the client:

1. **Show databases:**
   ```
   SHOW DATABASES
   ```

2. **Create a database:**
   ```
   CREATE DATABASE testdb
   ```

3. **Use a database:**
   ```
   USE DATABASE testdb
   ```

4. **Show tables:**
   ```
   SHOW TABLES
   ```

5. **Exit:**
   ```
   EXIT
   ```

## Troubleshooting

### Network Connectivity Issues

1. **Can't connect from Master to Slave:**
   ```bash
   # Test basic connectivity
   ping <SLAVE_IP>
   
   # Test port connectivity
   curl http://<SLAVE_IP>:8080/health
   ```
   
   **If ping fails:**
   - Check VirtualBox network settings (both VMs should use same network type)
   - Check firewall: `sudo ufw allow 8080/tcp`

2. **Connection refused:**
   - Verify SlaveServer is running on VM1
   - Ensure port 8080 is not in use: `sudo netstat -tulpn | grep 8080`

### JAR File Issues

1. **"Could not find or load main class":**
   ```bash
   # Verify JAR contents
   jar tf dbms-test.jar | grep -E "(Master|Slave)"
   
   # Correct usage:
   java -cp dbms-test.jar main.slave.SlaveServer    # For Slave
   java -cp dbms-test.jar main.master.Master        # For Master
   ```

### Python Connection Issues

1. **Verify SSH port forwarding is active:**
   ```bash
   curl http://localhost:9000/execute
   # Should return error about missing SQL, not connection error
   ```

2. **Check Master is running with HTTP API:**
   - Look for "Master HTTP API Server started on port 9000" message

## Main Classes Reference

| Class | Purpose | Usage |
|-------|---------|-------|
| `main.slave.SlaveServer` | Slave node HTTP server | `java -cp dbms-test.jar main.slave.SlaveServer [port]` |
| `main.slave.SlaveClient` | Direct CLI access to slave | `java -cp dbms-test.jar main.slave.SlaveClient` |
| `main.master.Master` | Master coordinator | `java -cp dbms-test.jar main.master.Master [host] [port]` |
| `main.Main` | Legacy direct access | `java -cp dbms-test.jar main.Main` |

## Package Structure

```
main/
├── Main.java              # Legacy direct access
├── master/                # Master Node (GDC)
│   ├── Master.java       # Main coordinator
│   ├── CatalogManager.java
│   ├── NodeRegistry.java
│   ├── NodePersistence.java
│   ├── ReplicationPersistence.java
│   └── handlers/
│       └── MasterExecuteHandler.java
├── slave/                 # Slave Nodes
│   ├── SlaveServer.java  # HTTP server
│   ├── SlaveClient.java  # Direct CLI
│   └── handlers/
│       ├── ExecuteHandler.java
│       └── HealthHandler.java
└── shared/                # Common functionality
    ├── network/           # HTTP client/utilities
    ├── auth/              # Authentication
    ├── database/          # SQL execution engine
    ├── transaction/       # Transaction/locking
    └── audit/             # Audit logging
```
