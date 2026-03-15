package main.slave;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks the last applied sequence number (LSN) for each table on this slave.
 * Used for replication consistency checks between master and slave.
 * 
 * @author GDC Implementation
 * @version 1.0
 */
public class SlaveSequenceTracker {
    
    private static final String SEQ_DIR = "data/sequences";
    private static final String SEQ_EXTENSION = ".lsn";
    
    // In-memory cache: database.table -> last applied sequence
    private static final ConcurrentHashMap<String, Long> sequences = new ConcurrentHashMap<>();
    
    static {
        loadAllSequences();
    }
    
    /**
     * Updates the sequence number for a table after applying a write operation.
     */
    public static void updateSequence(String database, String table, long sequenceNumber) {
        String key = database + "." + table;
        sequences.put(key, sequenceNumber);
        persistSequence(database, table, sequenceNumber);
    }
    
    /**
     * Gets the current sequence number for a table.
     */
    public static long getSequence(String database, String table) {
        String key = database + "." + table;
        return sequences.getOrDefault(key, 0L);
    }
    
    /**
     * Gets all sequence numbers as a map (for health check response).
     */
    public static Map<String, Long> getAllSequences() {
        return new HashMap<>(sequences);
    }
    
    /**
     * Loads all persisted sequences on startup.
     */
    private static void loadAllSequences() {
        File seqDir = new File(SEQ_DIR);
        if (!seqDir.exists()) {
            return;
        }
        
        // Walk through database directories
        File[] dbDirs = seqDir.listFiles(File::isDirectory);
        if (dbDirs == null) return;
        
        for (File dbDir : dbDirs) {
            String database = dbDir.getName();
            File[] seqFiles = dbDir.listFiles((dir, name) -> name.endsWith(SEQ_EXTENSION));
            if (seqFiles == null) continue;
            
            for (File seqFile : seqFiles) {
                String table = seqFile.getName().replace(SEQ_EXTENSION, "");
                try {
                    String content = new String(Files.readAllBytes(seqFile.toPath())).trim();
                    long seq = Long.parseLong(content);
                    sequences.put(database + "." + table, seq);
                } catch (IOException | NumberFormatException e) {
                    // Ignore corrupt files
                }
            }
        }
        
        System.out.println("Loaded " + sequences.size() + " sequence tracker(s)");
    }
    
    /**
     * Persists a sequence number to disk.
     */
    private static void persistSequence(String database, String table, long sequenceNumber) {
        try {
            Path dir = Paths.get(SEQ_DIR, database);
            Files.createDirectories(dir);
            
            Path seqFile = dir.resolve(table + SEQ_EXTENSION);
            Files.write(seqFile, String.valueOf(sequenceNumber).getBytes());
        } catch (IOException e) {
            System.err.println("Error persisting sequence: " + e.getMessage());
        }
    }
}

