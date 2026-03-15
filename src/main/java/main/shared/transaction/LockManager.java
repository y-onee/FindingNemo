package main.shared.transaction;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages database table locks for multi-user concurrency control.
 * Provides read and write locking mechanisms with conflict detection.
 * @author Saayonee Dhepe
 * @version 1.7
 */
public class LockManager {
    private static final Map<String, String> tableWriteLocks = new ConcurrentHashMap<>();
    private static final Map<String, Set<String>> tableReadLocks = new ConcurrentHashMap<>();

    /**
     * Acquires a write lock on a table for the specified user.
     */
    public static boolean acquireWriteLock(String tableName, String username) {
        String currentLockHolder = tableWriteLocks.get(tableName);
        if (currentLockHolder != null && !currentLockHolder.equals(username)) {
            System.out.println("WRITE CONFLICT: Table '" + tableName + "' is already locked by " + currentLockHolder);
            logConflict(username, "Write lock conflict - table locked by: " + currentLockHolder);
            return false;
        }

        Set<String> readers = tableReadLocks.get(tableName);
        if (readers != null && !readers.isEmpty()) {
            Set<String> otherReaders = new HashSet<>(readers);
            otherReaders.remove(username);
            if (!otherReaders.isEmpty()) {
                System.out.println("WRITE CONFLICT: Table '" + tableName + "' has active readers: " + otherReaders);
                logConflict(username, "Write lock conflict - active readers: " + otherReaders);
                return false;
            }
        }

        tableWriteLocks.put(tableName, username);
        System.out.println("User " + username + " acquired WRITE lock on " + tableName);
        showLockStatus();
        return true;
    }

    /**
     * Acquires a read lock on a table for the specified user.
     */
    public static boolean acquireReadLock(String tableName, String username) {
        String currentWriter = tableWriteLocks.get(tableName);
        if (currentWriter != null && !currentWriter.equals(username)) {
            System.out.println("READ CONFLICT: Table '" + tableName + "' is write locked by " + currentWriter);
            logConflict(username, "Read lock conflict - table write locked by: " + currentWriter);
            return false;
        }

        tableReadLocks.computeIfAbsent(tableName, k -> ConcurrentHashMap.newKeySet()).add(username);
        System.out.println("User " + username + " acquired READ lock on " + tableName);
        showLockStatus();
        return true;
    }

    /**
     * Releases a write lock on a table for the specified user.
     */
    public static void releaseWriteLock(String tableName, String username) {
        String currentHolder = tableWriteLocks.get(tableName);
        if (currentHolder != null && currentHolder.equals(username)) {
            tableWriteLocks.remove(tableName);
            System.out.println("User " + username + " released WRITE lock on " + tableName);
            showLockStatus();
        }
    }

    /**
     * Releases a read lock on a table for the specified user.
     */
    public static void releaseReadLock(String tableName, String username) {
        Set<String> readers = tableReadLocks.get(tableName);
        if (readers != null) {
            readers.remove(username);
            if (readers.isEmpty()) {
                tableReadLocks.remove(tableName);
            }
            System.out.println("User " + username + " released READ lock on " + tableName);
            showLockStatus();
        }
    }

    /**
     * Releases all locks held by the specified user.
     */
    public static void releaseAllLocks(String username) {
        List<String> tablesToRelease = new ArrayList<>();
        for (Map.Entry<String, String> entry : tableWriteLocks.entrySet()) {
            if (entry.getValue().equals(username)) {
                tablesToRelease.add(entry.getKey());
            }
        }
        for (String tableName : tablesToRelease) {
            releaseWriteLock(tableName, username);
        }

        for (String tableName : tableReadLocks.keySet()) {
            releaseReadLock(tableName, username);
        }

        System.out.println("User " + username + " released ALL locks");
    }

    /**
     * Logs lock conflict details for debugging and auditing.
     */
    private static void logConflict(String username, String conflictDetails) {
        String logMessage = String.format("CONFLICT - User: %s, Details: %s, Time: %s",
                username, conflictDetails, new Date());
        System.err.println(" " + logMessage);
    }

    /**
     * Displays the current lock status for all tables.
     */
    public static void showLockStatus() {
        System.out.println("=== LOCK STATUS ===");
        if (tableWriteLocks.isEmpty() && tableReadLocks.isEmpty()) {
            System.out.println("No active locks");
        } else {
            for (String table : tableWriteLocks.keySet()) {
                System.out.println("WRITE: " + table + " -> " + tableWriteLocks.get(table));
            }
            for (String table : tableReadLocks.keySet()) {
                System.out.println("READ:  " + table + " -> " + tableReadLocks.get(table));
            }
        }
        System.out.println("===================");
    }
}

