package main.master;

import java.io.*;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Write-Ahead Log (WAL) implementation for durability.
 * Each table has its own WAL file with monotonically increasing sequence numbers.
 * Log entries are written BEFORE the operation is executed on slaves.
 * 
 * Format: SEQ|TIMESTAMP|STATUS|OPERATION|SQL
 * Status: P=Pending, C=Committed, R=Rolled back
 * 
 * @author GDC Implementation
 * @version 1.0
 */
public class WriteAheadLog {
    
    private static final String WAL_DIR = "data/wal";
    private static final String WAL_EXTENSION = ".wal";
    private static final String SEQ_EXTENSION = ".seq";
    
    // Sequence counters per table (database.table -> sequence)
    private final ConcurrentHashMap<String, AtomicLong> sequenceCounters = new ConcurrentHashMap<>();
    
    public WriteAheadLog() {
        ensureWalDirectoryExists();
    }
    
    /**
     * Logs a write operation BEFORE execution. Returns the sequence number.
     */
    public long logBeforeWrite(String database, String table, String operation, String sql) {
        return logBeforeWriteFragment(database, table, null, operation, sql);
    }

    /**
     * Logs a write operation for a specific fragment (shard) BEFORE execution.
     * Fragment identifiers are appended to the WAL filename to support fragment-level WAL.
     */
    public long logBeforeWriteFragment(String database, String table, String fragmentId, String operation, String sql) {
        String tableKey = fragmentId == null
            ? database + "." + table
            : database + "." + table + "__" + fragmentId;
        long seq = getNextSequence(tableKey, fragmentId);
        
        String entry = formatEntry(seq, "P", operation, sql);
        appendToWal(database, table, fragmentId, entry);
        
        return seq;
    }
    
    /**
     * Marks a log entry as committed AFTER successful execution.
     */
    public void markCommitted(String database, String table, long sequenceNumber) {
        markCommitted(database, table, null, sequenceNumber);
    }

    public void markCommitted(String database, String table, String fragmentId, long sequenceNumber) {
        updateEntryStatus(database, table, fragmentId, sequenceNumber, "C");
    }
    
    /**
     * Marks a log entry as rolled back after failed execution.
     */
    public void markRolledBack(String database, String table, long sequenceNumber) {
        markRolledBack(database, table, null, sequenceNumber);
    }

    public void markRolledBack(String database, String table, String fragmentId, long sequenceNumber) {
        updateEntryStatus(database, table, fragmentId, sequenceNumber, "R");
    }
    
    /**
     * Gets the current sequence number for a table (last committed).
     */
    public long getCurrentSequence(String database, String table) {
        return getCurrentSequence(database, table, null);
    }

    public long getCurrentSequence(String database, String table, String fragmentId) {
        String tableKey = fragmentId == null
            ? database + "." + table
            : database + "." + table + "__" + fragmentId;
        return sequenceCounters
            .computeIfAbsent(tableKey, k -> new AtomicLong(loadSequence(database, table, fragmentId)))
            .get();
    }
    
    /**
     * Gets all pending (uncommitted) entries for recovery.
     */
    public List<WalEntry> getPendingEntries(String database, String table) {
        return getPendingEntries(database, table, null);
    }

    public List<WalEntry> getPendingEntries(String database, String table, String fragmentId) {
        List<WalEntry> pending = new ArrayList<>();
        Path walFile = getWalPath(database, table, fragmentId);
        
        if (!Files.exists(walFile)) {
            return pending;
        }
        
        try (BufferedReader reader = new BufferedReader(new FileReader(walFile.toFile()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                WalEntry entry = parseEntry(line);
                if (entry != null && entry.status.equals("P")) {
                    pending.add(entry);
                }
            }
        } catch (IOException e) {
            System.err.println("Error reading WAL for " + database + "." + table + ": " + e.getMessage());
        }
        
        return pending;
    }
    
    /**
     * Gets all entries from the WAL (for debugging/admin).
     */
    public List<WalEntry> getAllEntries(String database, String table) {
        return getAllEntries(database, table, null);
    }

    public List<WalEntry> getAllEntries(String database, String table, String fragmentId) {
        List<WalEntry> entries = new ArrayList<>();
        Path walFile = getWalPath(database, table, fragmentId);
        
        if (!Files.exists(walFile)) {
            return entries;
        }
        
        try (BufferedReader reader = new BufferedReader(new FileReader(walFile.toFile()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                WalEntry entry = parseEntry(line);
                if (entry != null) {
                    entries.add(entry);
                }
            }
        } catch (IOException e) {
            System.err.println("Error reading WAL: " + e.getMessage());
        }
        
        return entries;
    }
    
    /**
     * Truncates WAL up to a given sequence number (checkpoint).
     * Removes all committed entries up to and including the sequence number.
     */
    public void checkpoint(String database, String table, long upToSequence) {
        checkpoint(database, table, null, upToSequence);
    }

    public void checkpoint(String database, String table, String fragmentId, long upToSequence) {
        Path walFile = getWalPath(database, table, fragmentId);
        
        if (!Files.exists(walFile)) {
            return;
        }
        
        List<String> remainingEntries = new ArrayList<>();
        
        try (BufferedReader reader = new BufferedReader(new FileReader(walFile.toFile()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                WalEntry entry = parseEntry(line);
                if (entry != null && entry.sequenceNumber > upToSequence) {
                    remainingEntries.add(line);
                }
            }
        } catch (IOException e) {
            System.err.println("Error during checkpoint read: " + e.getMessage());
            return;
        }
        
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(walFile.toFile()))) {
            for (String entry : remainingEntries) {
                writer.write(entry);
                writer.newLine();
            }
        } catch (IOException e) {
            System.err.println("Error during checkpoint write: " + e.getMessage());
        }
    }
    
    // ========== Private Helper Methods ==========
    
    private void ensureWalDirectoryExists() {
        try {
            Files.createDirectories(Paths.get(WAL_DIR));
        } catch (IOException e) {
            System.err.println("Error creating WAL directory: " + e.getMessage());
        }
    }
    
    private Path getWalPath(String database, String table, String fragmentId) {
        try {
            Files.createDirectories(Paths.get(WAL_DIR, database));
        } catch (IOException e) {
            System.err.println("Error creating WAL database directory: " + e.getMessage());
        }
        String tableFile = fragmentId == null ? table : table + "__" + fragmentId;
        return Paths.get(WAL_DIR, database, tableFile + WAL_EXTENSION);
    }
    
    private Path getSeqPath(String database, String table, String fragmentId) {
        String tableFile = fragmentId == null ? table : table + "__" + fragmentId;
        return Paths.get(WAL_DIR, database, tableFile + SEQ_EXTENSION);
    }
    
    private long getNextSequence(String tableKey, String fragmentId) {
        String[] parts = tableKey.split("\\.");
        String database = parts[0];
        String table = parts[1];
        
        AtomicLong counter = sequenceCounters.computeIfAbsent(tableKey, 
            k -> new AtomicLong(loadSequence(database, table, fragmentId)));
        
        long seq = counter.incrementAndGet();
        saveSequence(database, table, fragmentId, seq);
        return seq;
    }
    
    private long loadSequence(String database, String table, String fragmentId) {
        Path seqFile = getSeqPath(database, table, fragmentId);
        
        if (Files.exists(seqFile)) {
            try {
                String content = new String(Files.readAllBytes(seqFile)).trim();
                return Long.parseLong(content);
            } catch (IOException | NumberFormatException e) {
                // Start from 0 if can't read
            }
        }
        return 0;
    }
    
    private void saveSequence(String database, String table, String fragmentId, long sequence) {
        Path seqFile = getSeqPath(database, table, fragmentId);
        
        try {
            Files.createDirectories(seqFile.getParent());
            Files.write(seqFile, String.valueOf(sequence).getBytes());
        } catch (IOException e) {
            System.err.println("Error saving sequence: " + e.getMessage());
        }
    }
    
    private String formatEntry(long seq, String status, String operation, String sql) {
        // Escape pipe characters in SQL
        String escapedSql = sql.replace("|", "\\|");
        return String.format("%d|%s|%s|%s|%s", seq, Instant.now().toString(), status, operation, escapedSql);
    }
    
    private void appendToWal(String database, String table, String fragmentId, String entry) {
        Path walFile = getWalPath(database, table, fragmentId);
        
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(walFile.toFile(), true))) {
            writer.write(entry);
            writer.newLine();
            writer.flush(); // Ensure durability
        } catch (IOException e) {
            System.err.println("Error writing to WAL: " + e.getMessage());
        }
    }
    
    private void updateEntryStatus(String database, String table, String fragmentId, long sequenceNumber, String newStatus) {
        Path walFile = getWalPath(database, table, fragmentId);
        
        if (!Files.exists(walFile)) {
            return;
        }
        
        List<String> updatedLines = new ArrayList<>();
        
        try (BufferedReader reader = new BufferedReader(new FileReader(walFile.toFile()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                WalEntry entry = parseEntry(line);
                if (entry != null && entry.sequenceNumber == sequenceNumber) {
                    // Update status in the line
                    String[] parts = line.split("\\|", 5);
                    if (parts.length >= 5) {
                        parts[2] = newStatus;
                        line = String.join("|", parts);
                    }
                }
                updatedLines.add(line);
            }
        } catch (IOException e) {
            System.err.println("Error updating WAL entry: " + e.getMessage());
            return;
        }
        
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(walFile.toFile()))) {
            for (String updatedLine : updatedLines) {
                writer.write(updatedLine);
                writer.newLine();
            }
        } catch (IOException e) {
            System.err.println("Error writing updated WAL: " + e.getMessage());
        }
    }
    
    private WalEntry parseEntry(String line) {
        if (line == null || line.isEmpty()) {
            return null;
        }
        
        String[] parts = line.split("\\|", 5);
        if (parts.length < 5) {
            return null;
        }
        
        try {
            long seq = Long.parseLong(parts[0]);
            String timestamp = parts[1];
            String status = parts[2];
            String operation = parts[3];
            String sql = parts[4].replace("\\|", "|"); // Unescape
            
            return new WalEntry(seq, timestamp, status, operation, sql);
        } catch (NumberFormatException e) {
            return null;
        }
    }
    
    /**
     * WAL Entry data class.
     */
    public static class WalEntry {
        public final long sequenceNumber;
        public final String timestamp;
        public final String status; // P=Pending, C=Committed, R=Rolled back
        public final String operation; // INSERT, UPDATE, DELETE, CREATE, DROP, TRUNCATE
        public final String sql;
        
        public WalEntry(long sequenceNumber, String timestamp, String status, String operation, String sql) {
            this.sequenceNumber = sequenceNumber;
            this.timestamp = timestamp;
            this.status = status;
            this.operation = operation;
            this.sql = sql;
        }
        
        @Override
        public String toString() {
            return String.format("[%d] %s %s: %s", sequenceNumber, status, operation, sql);
        }
    }
}

