package main.shared.database;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.*;
import java.util.stream.Stream;
import main.shared.transaction.TransactionManager;
import main.shared.transaction.LockManager;

/**
 * Handles all table query operations including CRUD operations, table management,
 * and transaction-aware data operations.
 * 
 * In Master/Slave architecture:
 * - Master manages databases (metadata only)
 * - Slaves store table data in: {originPath}/{database}/{table}.csv
 *
 * @author Saayonee Dhepe
 * @version 2.0 - Updated for Master/Slave architecture
 */
public class Query {

    /** Base path for table storage on Slave nodes */
    static String originPath = "./slave_data/tables/";

    /** Currently selected database name (set by Master via context) */
    static String currentDatabaseName = null;
    
    /** Currently selected database path */
    static Path currentPath = null;

    /**
     * Displays all available databases in the storage directory.
     */
    public static void showDatabase(){
        Path storagePath = Paths.get(originPath);
        System.out.println("Checking storage path: " + storagePath.toAbsolutePath());
        
        if (!Files.exists(storagePath)) {
            System.out.println("ERROR: Storage directory does not exist: " + storagePath.toAbsolutePath());
            System.out.println("Please create the directory or check the path configuration.");
            return;
        }
        
        if (!Files.isDirectory(storagePath)) {
            System.out.println("ERROR: Storage path is not a directory: " + storagePath.toAbsolutePath());
            return;
        }
        
        try(Stream<Path> paths = Files.list(storagePath)) {
            List<Path> dbs = paths.filter(Files::isDirectory).toList();

            if (dbs.isEmpty()) {
                System.out.println("No database found in: " + storagePath.toAbsolutePath());
            } else {
                System.out.println("Found " + dbs.size() + " database(s):");
                dbs.forEach(p -> System.out.println("  - " + p.getFileName()));
            }
        } catch (IOException e) {
            System.out.println("ERROR: Failed to read storage directory: " + storagePath.toAbsolutePath());
            System.out.println("Exception: " + e.getClass().getSimpleName() + " - " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * Creates a new database with the specified name.
     */
    public static void createDatabase(String databaseName) {
        Path storagePath = Paths.get(originPath);
        Path path = storagePath.resolve(databaseName);
        
        System.out.println("Attempting to create database: " + databaseName);
        System.out.println("Full path: " + path.toAbsolutePath());

        try {
            if (!Files.exists(storagePath)) {
                System.out.println("ERROR: Storage directory does not exist: " + storagePath.toAbsolutePath());
                System.out.println("Attempting to create storage directory...");
                try {
                    Files.createDirectories(storagePath);
                    System.out.println("Created storage directory: " + storagePath.toAbsolutePath());
                } catch (IOException e) {
                    throw new RuntimeException("Failed to create storage directory: " + storagePath.toAbsolutePath() + 
                                             " - " + e.getMessage(), e);
                }
            }
            
            if (!Files.isDirectory(storagePath)) {
                throw new RuntimeException("Storage path is not a directory: " + storagePath.toAbsolutePath());
            }
            
            Optional<Path> existingDb = Files.list(storagePath)
                    .filter(Files::isDirectory)
                    .findFirst();

            if (existingDb.isPresent()) {
                System.out.println("A database already exists: " + existingDb.get().getFileName());
                return;
            }
            
            Files.createDirectory(path);
            System.out.println("Successfully created Database: " + databaseName);
            System.out.println("Database location: " + path.toAbsolutePath());
        } catch (IOException e) {
            String errorMsg = "Error creating database: " + databaseName + 
                            "\nPath: " + path.toAbsolutePath() +
                            "\nException: " + e.getClass().getSimpleName() +
                            "\nMessage: " + e.getMessage();
            throw new RuntimeException(errorMsg, e);
        }
    }

    /**
     * Deletes the specified database.
     */
    public static void deleteDatabase(String databaseName) {
        Path path = Paths.get(originPath + databaseName);

        try {
            Files.delete(path);
        } catch (IOException e) {
            throw new RuntimeException("Error deleting database: " + databaseName, e);
        }
    }

    /**
     * Gets the current database path.
     */
    /**
     * Gets the current database name.
     * @return current database name or null if none selected
     */
    public static String getCurrentDatabaseName() {
        return currentDatabaseName;
    }
    
    /**
     * Gets the current database path.
     * @return current database path or null if none selected
     */
    public static Path getCurrentPath() {
        return currentPath;
    }

    /**
     * Selects a database for use in subsequent operations.
     */
    public static void useDatabase(String databaseName) {
        Path path = Paths.get(originPath + databaseName);

        if (Files.exists(path) && Files.isDirectory(path)) {
            currentPath = path;
            currentDatabaseName = databaseName;
            Indexing.buildAllIndexes(currentPath);
            System.out.println("Using Database " + databaseName);
        } else {
            System.out.println("Database " + databaseName + " not found");
        }
    }
    
    /**
     * Sets database context directly (used by Slave when receiving from Master).
     * Creates the database directory if it doesn't exist.
     * 
     * @param databaseName the database name from Master's context
     */
    public static void useDatabaseDirect(String databaseName) {
        Path path = Paths.get(originPath, databaseName);
        
        try {
            // Ensure base and database directory exists
            if (!Files.exists(path)) {
                Files.createDirectories(path);
            }
            currentPath = path;
            currentDatabaseName = databaseName;
            Indexing.buildAllIndexes(currentPath);
        } catch (IOException e) {
            System.err.println("Warning: Could not create database directory: " + e.getMessage());
            // Still set the path even if directory creation fails
            currentPath = path;
            currentDatabaseName = databaseName;
        }
    }
    
    /**
     * Deletes all tables for a database (called when Master deletes a database).
     * 
     * @param databaseName the database name
     */
    public static void deleteDatabaseTables(String databaseName) {
        Path dbPath = Paths.get(originPath, databaseName);
        
        if (!Files.exists(dbPath)) {
            System.out.println("No tables found for database: " + databaseName);
            return;
        }
        
        try {
            // Delete all files in database directory
            Files.walk(dbPath)
                 .sorted(Comparator.reverseOrder())
                 .forEach(path -> {
                     try {
                         Files.delete(path);
                     } catch (IOException e) {
                         System.err.println("Warning: Could not delete: " + path);
                     }
                 });
            
            // Clear current path if it was this database
            if (databaseName.equals(currentDatabaseName)) {
                currentPath = null;
                currentDatabaseName = null;
            }
            
            System.out.println("Deleted all tables for database: " + databaseName);
        } catch (IOException e) {
            System.err.println("Error deleting database tables: " + e.getMessage());
        }
    }

    /**
     * Creates a new table with the specified columns.
     */
    public static void createTable(String tableName, String[] columns) {
        Path path = currentPath.resolve(tableName+".csv");

        if(Files.exists(path)) {
            System.out.println("Table " + tableName + " already exists");
        } else {
            try {
                Files.createFile(path);
                String[] columnsWithId = new String[columns.length+1];
                columnsWithId[0] = "id";
                System.arraycopy(columns, 0, columnsWithId, 1, columns.length);
                addColumns(path, columnsWithId);
                System.out.println("Created Table " + tableName);
            } catch (IOException e) {
                throw new RuntimeException("Error creating table: " + tableName, e);
            }
        }

        if(columns.length == 0) {
            System.out.println("Error: No columns specified.");
            return;
        }
    }

    /**
     * Adds column headers to a newly created table file.
     */
    public static void addColumns(Path path, String[] columns) {
        try{
            BufferedWriter writer = Files.newBufferedWriter(path, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            writer.write(String.join(",", columns).replaceAll(" ", ""));
            writer.newLine();
            writer.close();
        } catch (IOException e) {
            throw new RuntimeException("Error adding columns to table", e);
        }
    }

    /**
     * Calculates the next available ID for a table.
     */
    private static int nextID(String tableName) throws IOException {
        Path path = currentPath.resolve(tableName + ".csv");

        if (Files.exists(path)) {
            try {
                List<String> lines = Files.readAllLines(path);
                if (lines.size() <= 1) return 1;

                String lastLine = lines.getLast();
                if (lastLine.isEmpty()) return 1;

                String lastId = lastLine.split(",")[0];
                if (lastId.isEmpty()) return 1;

                int id = Integer.parseInt(lastId);
                return id+1;
            } catch (IOException e) {
                return 1;
            }
        }
        return 1;
    }

    /**
     * Direct insert method for transaction commit process (bypasses transaction queue).
     */
    public static void insertColumnsDirect(String[] values, String tableName) {
        Path path = currentPath.resolve(tableName+".csv");
        if (!Files.exists(path)) {
            System.out.println("Table " + tableName + " doesn't exist.");
            return;
        }

        try {
            List<String> lines = Files.readAllLines(path);
            if (lines.isEmpty()) {
                System.out.println("Table " + tableName + " is empty or corrupted.");
                return;
            }

            String[] headers = lines.getFirst().split(",");
            int expectedColumnCount = headers.length - 1;
            boolean idProvided = values.length == expectedColumnCount + 1;

            if (!idProvided && values.length != expectedColumnCount) {
                System.out.println("Column count mismatch: Expected " + expectedColumnCount + " values, but got " + values.length);
                return;
            }

            int nextID;
            String[] valuesWithId;
            if (idProvided) {
                valuesWithId = values;
                try {
                    nextID = Integer.parseInt(values[0]);
                } catch (NumberFormatException e) {
                    System.out.println("Invalid id supplied for insert");
                    return;
                }
            } else {
                nextID = nextID(tableName);
                valuesWithId = new String[values.length + 1];
            valuesWithId[0] = String.valueOf(nextID);
            System.arraycopy(values, 0, valuesWithId, 1, values.length);
            }

            BufferedWriter writer = Files.newBufferedWriter(path, StandardOpenOption.APPEND);
            writer.write(String.join(",", valuesWithId).replaceAll(" ", ""));
            writer.newLine();
            writer.close();

            int newRowNumber = lines.size() - 1;
            Indexing.addToIndex(tableName, nextID, newRowNumber);

            System.out.println("1 row inserted into " + tableName);
        } catch (IOException e) {
            System.out.println("Error inserting data: " + e.getMessage());
        }
    }

    /**
     * Transaction-aware insert method.
     */
    public static void insertColumns(String[] values, String tableName) {
        String currentUser = TransactionManager.getCurrentUser();
        if (currentUser != null && TransactionManager.isUserInTransaction(currentUser)) {
            try {
                TransactionManager.addInsert(currentUser, tableName, values);
                return;
            } catch (Exception e) {
                System.out.println("Failed due to conflicting locks " + e.getMessage());
                return;
            }
        }

        insertColumnsDirect(values, tableName);
    }

    /**
     * Direct delete method for transaction commit process.
     */
    public static void deleteFromTableDirect(String tableName, String columnName, String conditionValue) {
        Path path = currentPath.resolve(tableName + ".csv");
        if (!Files.exists(path)) {
            System.out.println("Table doesn't exist");
            return;
        }

        try {
            if (columnName.equals("id")) {
                try {
                    int deleteId = Integer.parseInt(conditionValue);
                    Integer rowNumber = Indexing.getRowNumber(tableName, deleteId);

                    if (rowNumber != null) {
                        List<String> lines = Files.readAllLines(path);

                        List<String> newLines = new ArrayList<>();
                        for (int i = 0; i < lines.size(); i++) {
                            if (i != rowNumber) {
                                newLines.add(lines.get(i));
                            }
                        }

                        Files.write(path, newLines);
                        Indexing.removeFromIndex(tableName, deleteId);
                        System.out.println("1 row(s) deleted");
                        return;
                    } else {
                        System.out.println("ID " + deleteId + " not found");
                        return;
                    }
                } catch (NumberFormatException e) {
                }
            }

            List<String> lines = Files.readAllLines(path);
            List<String> newLines = new ArrayList<>();
            newLines.add(lines.getFirst());

            int deleted = 0;
            for (int i = 1; i < lines.size(); i++) {
                if (lines.get(i).contains(conditionValue)) {
                    deleted++;
                } else {
                    newLines.add(lines.get(i));
                }
            }

            Files.write(path, newLines);
            System.out.println(deleted + " row(s) deleted");

        } catch (IOException e) {
            System.out.println("Error: " + e.getMessage());
        }
    }

    /**
     * Transaction-aware delete method.
     */
    public static void deleteFromTable(String tableName, String column, String value) {
        String currentUser = TransactionManager.getCurrentUser();
        if (currentUser != null && TransactionManager.isUserInTransaction(currentUser)) {
            try {
                TransactionManager.addDelete(currentUser, tableName, column, value);
                return;
            } catch (Exception e) {
                System.out.println("Failed due to conflicting locks " + e.getMessage());
            }
        }

        deleteFromTableDirect(tableName, column, value);
    }

    /**
     * Direct update method for transaction commit process.
     */
    public static void updateTableDirect(String tableName, String setColumn, String setValue, String whereColumn, String whereValue) {
        Path path = currentPath.resolve(tableName + ".csv");
        if (!Files.exists(path)) {
            System.out.println("Table doesn't exist");
            return;
        }

        try {
            List<String> lines = Files.readAllLines(path);
            if (lines.size() <= 1) {
                System.out.println("Table is empty");
                return;
            }

            String[] headers = lines.getFirst().split(",");

            if (whereColumn.equals("id")) {
                int whereId = Integer.parseInt(whereValue);
                Integer rowNumber = Indexing.getRowNumber(tableName, whereId);

                if (rowNumber == null) {
                    System.out.println("ID " + whereId + " not found");
                    return;
                }

                int setIndex = -1;
                for (int i = 0; i < headers.length; i++) {
                    if (headers[i].equals(setColumn)) {
                        setIndex = i;
                        break;
                    }
                }

                if (setIndex == -1) {
                    System.out.println("Column '" + setColumn + "' not found");
                    return;
                }

                String[] row = lines.get(rowNumber).split(",");
                row[setIndex] = setValue;
                lines.set(rowNumber, String.join(",", row));
                Files.write(path, lines);

                if (setColumn.equals("id")) {
                    int newId = Integer.parseInt(setValue);
                    Indexing.removeFromIndex(tableName, whereId);
                    Indexing.addToIndex(tableName, newId, rowNumber);
                }

                System.out.println("1 row(s) updated");
                return;
            }

            int setIndex = -1;
            int whereIndex = -1;

            for (int i = 0; i < headers.length; i++) {
                if (headers[i].equals(setColumn)) setIndex = i;
                if (headers[i].equals(whereColumn)) whereIndex = i;
            }

            if (setIndex == -1 || whereIndex == -1) {
                System.out.println("Column not found");
                return;
            }

            int updated = 0;
            for (int i = 1; i < lines.size(); i++) {
                String[] row = lines.get(i).split(",");
                if (row.length > whereIndex && row[whereIndex].equals(whereValue)) {
                    row[setIndex] = setValue;
                    lines.set(i, String.join(",", row));
                    updated++;

                    if (setColumn.equals("id")) {
                        int oldId = Integer.parseInt(lines.get(i).split(",")[0]);
                        int newId = Integer.parseInt(setValue);
                        Indexing.removeFromIndex(tableName, oldId);
                        Indexing.addToIndex(tableName, newId, i);
                    }
                }
            }

            Files.write(path, lines);
            System.out.println(updated + " row(s) updated");

        } catch (Exception e) {
            System.out.println("Error: " + e.getMessage());
        }
    }

    /**
     * Transaction-aware update method.
     */
    public static void updateTable(String tableName, String setCol, String setVal, String whereCol, String whereVal) {
        String currentUser = TransactionManager.getCurrentUser();
        if (currentUser != null && TransactionManager.isUserInTransaction(currentUser)) {
            try {
                TransactionManager.addUpdate(currentUser, tableName, setCol, setVal, whereCol, whereVal);
                return;
            } catch (Exception e) {
                System.out.println("Failed due to conflicting locks " + e.getMessage());
            }
        }

        updateTableDirect(tableName, setCol, setVal, whereCol, whereVal);
    }

    /**
     * Displays all tables in the current database.
     */
    public static void showTables(){
        if (currentPath == null) {
            System.out.println("No database selected. Use 'USE DATABASE' first.");
            return;
        }

        try(Stream<Path> paths = Files.list(currentPath)) {
            List<Path> tables = paths
                    .filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".csv"))
                    .sorted()
                    .toList();

            if (tables.isEmpty()) {
                System.out.println("No tables found in database: " + currentPath.getFileName());
            } else {
                System.out.println("Tables in database '" + currentPath.getFileName() + "':");
                tables.forEach(p -> {
                    String fileName = p.getFileName().toString();
                    String tableName = fileName.substring(0, fileName.lastIndexOf('.'));
                    System.out.println("  " + tableName);
                });
            }
        } catch (IOException e) {
            System.out.println("Error reading database: " + e.getMessage());
        }
    }

    /**
     * Checks if a table exists in the current database.
     */
    public static boolean tableExists(String tableName) {
        if (currentPath == null) return false;
        Path path = currentPath.resolve(tableName + ".csv");
        return(Files.exists(path));
    }

    /**
     * Deletes a table from the current database.
     */
    public static void deleteTable(String tableName) {
        Path path = currentPath.resolve(tableName + ".csv");
        if (Files.exists(path)) {
            try {
                Files.delete(path);
                System.out.println("Deleted table " + tableName);
            } catch (IOException e) {
                throw new RuntimeException("Error deleting table: " + tableName, e);
            }
        }
    }

    /**
     * Removes all data from a table while preserving the table structure.
     */
    public static void truncateTable(String tableName) {
        Path path = currentPath.resolve(tableName + ".csv");
        if (Files.exists(path)) {
            try {
                List<String> lines = Files.readAllLines(path);
                if (!lines.isEmpty()) {
                    String columns = lines.getFirst();
                    Files.write(path, Collections.singletonList(columns));
                    System.out.println("Table " + tableName + " truncated");
                }
            } catch (IOException e) {
                System.out.println("Error truncating table: " + e.getMessage());
            }
        } else {
            System.out.println("Table " + tableName + " doesn't exist");
        }
    }

    /**
     * Selects and displays all data from a table.
     */
    public static void selectAllFromTable(String tableName) {
        if (!tableExists(tableName)) {
            System.out.println("Table doesn't exist");
            return;
        }

        String username = TransactionManager.getCurrentUser();

        if (username != null && TransactionManager.isUserInTransaction(username)) {
            if (!LockManager.acquireReadLock(tableName, username)) {
                System.out.println("User " + username + " cannot acquire read lock for SELECT on table: " + tableName);
                return;
            }
        }

        try {
            Path path = currentPath.resolve(tableName + ".csv");
            List<String> lines = Files.readAllLines(path);

            if (lines.isEmpty()) {
                System.out.println("Table is empty");
                return;
            }

            String userContext = username != null ? " (queried by: " + username + ")" : "";
            System.out.println("=== " + tableName + userContext + " ===");
            System.out.println(lines.getFirst());
            System.out.println("-".repeat(lines.getFirst().length()));

            for (int i = 1; i < lines.size(); i++) {
                System.out.println(lines.get(i));
            }

            System.out.println("Total rows: " + (lines.size() - 1));

        } catch (IOException e) {
            System.out.println("Error reading table: " + e.getMessage());
        } finally {
            if (username != null && TransactionManager.isUserInTransaction(username)) {
                LockManager.releaseReadLock(tableName, username);
            }
        }
    }

    /**
     * Selects specific columns from a table with a WHERE condition.
     */
    public static void selectColumnsWithCondition(String tableName, String[] columns, String whereColumn, String whereValue) {
        if (!tableExists(tableName)) {
            System.out.println("Table doesn't exist");
            return;
        }

        String username = TransactionManager.getCurrentUser();

        if (username != null && TransactionManager.isUserInTransaction(username)) {
            if (!LockManager.acquireReadLock(tableName, username)) {
                System.out.println("User " + username + " cannot acquire read lock for SELECT on table: " + tableName);
                return;
            }
        }

        try {
            if (whereColumn.equals("id")) {
                try {
                    int searchId = Integer.parseInt(whereValue);
                    Integer rowNumber = Indexing.getRowNumber(tableName, searchId);

                    if (rowNumber != null) {
                        Path path = currentPath.resolve(tableName + ".csv");
                        List<String> lines = Files.readAllLines(path);

                        if (rowNumber < lines.size()) {
                            String[] headers = lines.getFirst().split(",");
                            String[] targetRow = lines.get(rowNumber).split(",");

                            List<Integer> columnIndexes = new ArrayList<>();
                            for (String col : columns) {
                                for (int i = 0; i < headers.length; i++) {
                                    if (headers[i].equals(col.trim())) {
                                        columnIndexes.add(i);
                                        break;
                                    }
                                }
                            }

                            System.out.println(String.join(", ", columns));
                            List<String> selectedValues = new ArrayList<>();
                            for (int colIndex : columnIndexes) {
                                selectedValues.add(targetRow[colIndex]);
                            }
                            System.out.println(String.join(", ", selectedValues));
                            System.out.println("1 row(s) found");
                            return;
                        }
                    } else {
                        System.out.println("ID " + searchId + " not found");
                        return;
                    }
                } catch (NumberFormatException e) {
                } catch (IOException e) {
                    System.out.println("Error reading table");
                    return;
                }
            }

            Path path = currentPath.resolve(tableName + ".csv");
            List<String> lines = Files.readAllLines(path);
            if (lines.isEmpty()) {
                System.out.println("Table is empty");
                return;
            }

            String[] headers = lines.getFirst().split(",");

            List<Integer> columnIndexes = new ArrayList<>();
            for (String col : columns) {
                boolean found = false;
                for (int i = 0; i < headers.length; i++) {
                    if (headers[i].equals(col.trim())) {
                        columnIndexes.add(i);
                        found = true;
                        break;
                    }
                }
                if (!found) {
                    System.out.println("Column '" + col + "' not found");
                    return;
                }
            }

            int whereIndex = -1;
            for (int i = 0; i < headers.length; i++) {
                if (headers[i].equals(whereColumn)) {
                    whereIndex = i;
                    break;
                }
            }
            if (whereIndex == -1) {
                System.out.println("WHERE column '" + whereColumn + "' not found");
                return;
            }

            String userContext = username != null ? " (queried by: " + username + ")" : "";
            System.out.println("=== " + tableName + userContext + " ===");
            System.out.println(String.join(", ", columns));
            System.out.println("-".repeat(String.join(", ", columns).length()));

            int count = 0;
            for (int i = 1; i < lines.size(); i++) {
                String[] row = lines.get(i).split(",");
                if (row.length > whereIndex && row[whereIndex].equals(whereValue)) {
                    List<String> selectedValues = new ArrayList<>();
                    for (int colIndex : columnIndexes) {
                        selectedValues.add(row[colIndex]);
                    }
                    System.out.println(String.join(", ", selectedValues));
                    count++;
                }
            }

            System.out.println(count + " row(s) found");

        } catch (IOException e) {
            System.out.println("Error reading table");
        } finally {
            if (username != null && TransactionManager.isUserInTransaction(username)) {
                LockManager.releaseReadLock(tableName, username);
            }
        }
    }
}

