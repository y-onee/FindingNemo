# Sharding Usage (Horizontal & Vertical)

- Sharding is specified at CREATE TABLE time; when sharding is used, table replication is skipped and nodes must be healthy & in-sync or creation fails.
- Primary key `id` must exist in every vertical fragment; for vertical shards the master auto-assigns ids on insert.
- Horizontal UPDATE/DELETE must include a WHERE on the shard column; vertical UPDATE/DELETE require `WHERE id=<value>`.

## Horizontal Sharding (list-based)
- Syntax: `CREATE TABLE <table> (<cols>) SHARD HORIZONTAL (<col>-<value>:<nodeId>,...)`
- Example:
  - `CREATE TABLE customers (name,country) SHARD HORIZONTAL (country-india:Slave1, country-usa:Slave2)`
  - CREATE TABLE fish1 (fishname,location,qty,time) SHARD HORIZONTAL (location-india:s2, location-usa:s3, location-china:s1)
- Behavior:
  - Shard column value routes INSERT/SELECT/UPDATE/DELETE to the mapped node.
  - Reads without shard filter fan out to all shard nodes and aggregate raw results.
  - Fragment WAL file name: `<table>__<nodeId>_<value>.wal`

## Vertical Sharding (column-based)
- Syntax: `CREATE TABLE <table> (<cols>) SHARD VERTICAL (<col>:<nodeId>,...)`
- Example:
  - `CREATE TABLE profile (name,email,city,country) SHARD VERTICAL (name:Slave1, email:Slave1, city:Slave2, country:Slave2)`

  CREATE TABLE profile (name,email,city,country) SHARD VERTICAL (name:s1, email:s1, city:s2, country:s3)
- Behavior:
  - Table is split by column groups; `id` is stored on every fragment.
  - INSERT is decomposed and sent to each node with the same generated id.
  - SELECT is routed to one node if all requested columns live there; otherwise it gathers per-node outputs.
  - UPDATE/DELETE require `WHERE id=...` and are applied to the relevant fragments.
  - Fragment WAL file name: `<table>__<nodeId>.wal`

