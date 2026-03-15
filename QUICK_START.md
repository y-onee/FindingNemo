# Quick Start Guide

## Prerequisites
- Java 21+
- Maven 3.6+

## Setup (5 Steps)

1. **Get code**
   ```bash
   git clone <repo> && cd findingnemo
   ```

2. **Build**
   ```bash
   ./build-jar.sh
   # Creates: target/dbms-test.jar
   ```

3. **Data directories (created automatically)**
   ```
   ./master_data/databases/   # Master stores database metadata
   ./slave_data/tables/       # Slaves store table CSV files
   ```

4. **Start Slave Node** (Terminal 1)
   ```bash
   java -cp target/dbms-test.jar main.slave.SlaveServer
   ```

5. **Start Master Node** (Terminal 2)
   ```bash
   java -cp target/dbms-test.jar main.master.Master
   ```

## Usage
- Login via Master terminal (option 1)
- Run SQL commands: `SHOW DATABASES`, `CREATE DATABASE testdb`, etc.
- **Database operations** handled locally on Master
- **Table operations** forwarded to Slave Nodes

## Architecture
```
┌────────────────────────┐         ┌────────────────────────┐
│      Master Node       │  HTTP   │      Slave Node        │
│                        │ ──────► │                        │
│ - Database management  │         │ - Table storage only   │
│ - ./master_data/       │         │ - ./slave_data/        │
└────────────────────────┘         └────────────────────────┘
```

## Package Structure
```
main/
├── master/     # Master Node (databases + query routing)
├── slave/      # Slave Nodes (table storage + execution)
└── shared/     # Common functionality (network, auth, database, etc.)
```

## Troubleshooting
- **No nodes available:** Start Slave Node first
- **Port in use:** Use different port: `java -cp target/dbms-test.jar main.slave.SlaveServer 8081`
- **No database selected:** Use `USE DATABASE <name>` before table operations
