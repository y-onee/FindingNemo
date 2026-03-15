package main.master;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;

/**
 * Manages databases at the Master level.
 * Databases exist only on Master; Slaves only store table data.
 * 
 * @author GDC Implementation
 * @version 2.0 - Master/Slave architecture
 */
public class DatabaseManager {
    
    /** Base path for Master's database storage */
    private static final String MASTER_DATA_PATH = "./master_data/databases/";
    
    /** Currently selected database */
    private String currentDatabase = null;
    
    /** In-memory cache of databases */
    private final Set<String> databases = new HashSet<>();
    
    public DatabaseManager() {
        // Ensure master data directory exists
        try {
            Files.createDirectories(Paths.get(MASTER_DATA_PATH));
        } catch (IOException e) {
            System.err.println("Warning: Could not create master data directory: " + e.getMessage());
        }
        
        // Load existing databases
        loadDatabases();
    }
    
    /**
     * Loads existing databases from file system.
     */
    private void loadDatabases() {
        Path storagePath = Paths.get(MASTER_DATA_PATH);
        
        if (!Files.exists(storagePath)) {
            return;
        }
        
        try (Stream<Path> paths = Files.list(storagePath)) {
            paths.filter(Files::isDirectory)
                 .forEach(p -> databases.add(p.getFileName().toString()));
            
            if (!databases.isEmpty()) {
                System.out.println("Master: Loaded " + databases.size() + " database(s): " + databases);
            }
        } catch (IOException e) {
            System.err.println("Warning: Could not load databases: " + e.getMessage());
        }
    }
    
    /**
     * Creates a new database on Master.
     * 
     * @param databaseName the database name
     * @return result message
     */
    public String createDatabase(String databaseName) {
        if (databases.contains(databaseName)) {
            return "Database " + databaseName + " already exists";
        }
        
        Path dbPath = Paths.get(MASTER_DATA_PATH, databaseName);
        
        try {
            Files.createDirectories(dbPath);
            databases.add(databaseName);
            
            // Create metadata file
            Path metaFile = dbPath.resolve("_metadata.txt");
            Files.writeString(metaFile, "created=" + System.currentTimeMillis() + "\n");
            
            return "Created Database " + databaseName;
        } catch (IOException e) {
            return "ERROR: Failed to create database: " + e.getMessage();
        }
    }
    
    /**
     * Deletes a database from Master.
     * 
     * @param databaseName the database name
     * @return result message
     */
    public String deleteDatabase(String databaseName) {
        if (!databases.contains(databaseName)) {
            return "Database " + databaseName + " does not exist";
        }
        
        Path dbPath = Paths.get(MASTER_DATA_PATH, databaseName);
        
        try {
            // Delete all files in database directory
            if (Files.exists(dbPath)) {
                Files.walk(dbPath)
                     .sorted(Comparator.reverseOrder())
                     .forEach(path -> {
                         try {
                             Files.delete(path);
                         } catch (IOException e) {
                             System.err.println("Warning: Could not delete: " + path);
                         }
                     });
            }
            
            databases.remove(databaseName);
            
            if (databaseName.equals(currentDatabase)) {
                currentDatabase = null;
            }
            
            return "Deleted Database " + databaseName;
        } catch (IOException e) {
            return "ERROR: Failed to delete database: " + e.getMessage();
        }
    }
    
    /**
     * Selects a database for use.
     * 
     * @param databaseName the database name
     * @return result message
     */
    public String useDatabase(String databaseName) {
        if (!databases.contains(databaseName)) {
            return "Database " + databaseName + " not found";
        }
        
        currentDatabase = databaseName;
        return "Using Database " + databaseName;
    }
    
    /**
     * Lists all databases.
     * 
     * @return result message with database list
     */
    public String showDatabases() {
        StringBuilder sb = new StringBuilder();
        sb.append("Checking storage path: ").append(Paths.get(MASTER_DATA_PATH).toAbsolutePath()).append("\n");
        
        if (databases.isEmpty()) {
            sb.append("No databases found");
        } else {
            sb.append("Found ").append(databases.size()).append(" database(s):\n");
            for (String db : databases) {
                sb.append("  - ").append(db).append("\n");
            }
        }
        
        return sb.toString().trim();
    }
    
    /**
     * Gets the currently selected database.
     * 
     * @return current database name or null
     */
    public String getCurrentDatabase() {
        return currentDatabase;
    }
    
    /**
     * Checks if a database exists.
     * 
     * @param databaseName the database name
     * @return true if exists
     */
    public boolean databaseExists(String databaseName) {
        return databases.contains(databaseName);
    }
    
    /**
     * Gets all database names.
     * 
     * @return set of database names
     */
    public Set<String> getAllDatabases() {
        return new HashSet<>(databases);
    }
    
    /**
     * Registers a table in the database metadata.
     * Called when a table is created on a slave.
     * 
     * @param databaseName the database name
     * @param tableName the table name
     */
    public void registerTable(String databaseName, String tableName) {
        Path dbPath = Paths.get(MASTER_DATA_PATH, databaseName);
        Path tablesFile = dbPath.resolve("_tables.txt");
        
        try {
            Set<String> tables = new HashSet<>();
            
            // Load existing tables
            if (Files.exists(tablesFile)) {
                tables.addAll(Files.readAllLines(tablesFile));
            }
            
            // Add new table
            tables.add(tableName);
            
            // Save
            Files.write(tablesFile, tables);
            
        } catch (IOException e) {
            System.err.println("Warning: Could not register table: " + e.getMessage());
        }
    }
    
    /**
     * Removes a table from database metadata.
     * 
     * @param databaseName the database name
     * @param tableName the table name
     */
    public void unregisterTable(String databaseName, String tableName) {
        Path dbPath = Paths.get(MASTER_DATA_PATH, databaseName);
        Path tablesFile = dbPath.resolve("_tables.txt");
        
        try {
            if (Files.exists(tablesFile)) {
                Set<String> tables = new HashSet<>(Files.readAllLines(tablesFile));
                tables.remove(tableName);
                Files.write(tablesFile, tables);
            }
        } catch (IOException e) {
            System.err.println("Warning: Could not unregister table: " + e.getMessage());
        }
    }
    
    /**
     * Gets tables in a database.
     * 
     * @param databaseName the database name
     * @return set of table names
     */
    public Set<String> getTables(String databaseName) {
        Path dbPath = Paths.get(MASTER_DATA_PATH, databaseName);
        Path tablesFile = dbPath.resolve("_tables.txt");
        
        try {
            if (Files.exists(tablesFile)) {
                return new HashSet<>(Files.readAllLines(tablesFile));
            }
        } catch (IOException e) {
            System.err.println("Warning: Could not read tables: " + e.getMessage());
        }
        
        return new HashSet<>();
    }
}

