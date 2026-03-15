package main.shared.database;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

/**
 * Provides indexing functionality for database tables to enable fast ID-based lookups.
 * Maintains an in-memory index mapping table IDs to their row numbers in CSV files.
 *
 * @author Saayonee Dhepe
 * @version 1.3
 */
public class Indexing {

    /**
     * Main index storage: Maps table names to NavigableMaps that map IDs to row numbers.
     */
    public static Map<String, NavigableMap<Integer, Integer>> idIndex = new TreeMap<>();

    /**
     * Adds an entry to the index for a specific table.
     */
    public static void addToIndex(String tableName, Integer id, Integer rowNum){
        idIndex.computeIfAbsent(tableName, k -> new TreeMap<>()).put(id, rowNum);
    }

    /**
     * Removes an entry from the index for a specific table.
     */
    public static void removeFromIndex(String tableName, int id) {
        NavigableMap<Integer, Integer> tableIndex = idIndex.get(tableName);
        if (tableIndex != null) {
            tableIndex.remove(id);
        }
    }

    /**
     * Retrieves the row number for a specific ID in a table.
     */
    public static Integer getRowNumber(String tableName, int id) {
        NavigableMap<Integer, Integer> tableIndex = idIndex.get(tableName);
        return tableIndex != null ? tableIndex.get(id) : null;
    }

    /**
     * Builds indexes for all tables in the current database directory.
     */
    public static void buildAllIndexes(Path currentPath) {
        idIndex.clear();
        try (Stream<Path> paths = Files.list(currentPath)) {
            paths.filter(p -> p.toString().endsWith(".csv"))
                    .forEach(tableFile -> {
                        String tableName = tableFile.getFileName().toString().replace(".csv", "");
                        buildIndexForTable(tableName, currentPath);
                    });
        } catch (IOException e) {
            System.out.println("Error building indexes: " + e.getMessage());
        }
    }

    /**
     * Builds the index for a specific table by reading its CSV file.
     */
    public static void buildIndexForTable(String tableName, Path currentPath) {
        try {
            Path tableFile = currentPath.resolve(tableName + ".csv");
            List<String> lines = Files.readAllLines(tableFile);

            NavigableMap<Integer, Integer> tableIndex = new TreeMap<>();
            for (int i = 1; i < lines.size(); i++) {
                String[] row = lines.get(i).split(",");
                if (row.length > 0 && !row[0].isEmpty()) {
                    try {
                        int id = Integer.parseInt(row[0]);
                        tableIndex.put(id, i);
                    } catch (NumberFormatException e) {
                        System.out.println("Warning: Invalid ID format in table " + tableName + ", row " + i);
                    }
                }
            }
            idIndex.put(tableName, tableIndex);

        } catch (IOException e) {
            System.out.println("Error reading table file for indexing: " + tableName);
        } catch (Exception e) {
            System.out.println("Error building index for " + tableName + ": " + e.getMessage());
        }
    }
}

