package main.shared.transaction;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import main.shared.database.Query;

/**
 * Manages multi-user transactions with locking and concurrency control.
 * Handles transaction lifecycle including begin, commit, rollback, and operation queuing.
 *
 * @author Saayonee Dhepe
 * @version 1.1
 */
public class TransactionManager {

    private static final Map<String, Map<String, List<Object[]>>> userTransactionData = new ConcurrentHashMap<>();
    private static String currentActiveUser = null;

    private static final String INSERT_OPERATION = "INSERT";
    private static final String DELETE_OPERATION = "DELETE";
    private static final String UPDATE_OPERATION = "UPDATE";

    /**
     * Begins a transaction for the specified user.
     */
    public static void beginTransactionAsUser(String username) {
        if (userTransactionData.containsKey(username)) {
            System.out.println("User " + username + " already has an active transaction");
            return;
        }

        userTransactionData.put(username, new HashMap<>());
        currentActiveUser = username;

        System.out.println("Transaction started for user: " + username);
        UserSessionManager.startUserTransaction(username);
    }

    /**
     * Commits all changes in the user's transaction.
     */
    public static void commit(String username) {
        if (!userTransactionData.containsKey(username)) {
            System.out.println("No transaction in progress for user: " + username);
            return;
        }

        try {
            Map<String, List<Object[]>> transactionData = userTransactionData.get(username);

            for (String tableName : transactionData.keySet()) {
                for (Object[] change : transactionData.get(tableName)) {
                    String operation = (String) change[0];
                    switch (operation) {
                        case INSERT_OPERATION:
                            Query.insertColumnsDirect((String[]) change[1], tableName);
                            break;
                        case DELETE_OPERATION:
                            Query.deleteFromTableDirect(tableName, (String) change[1], (String) change[2]);
                            break;
                        case UPDATE_OPERATION:
                            Query.updateTableDirect(tableName, (String) change[1], (String) change[2],
                                    (String) change[3], (String) change[4]);
                            break;
                    }
                }
            }

            LockManager.releaseAllLocks(username);

            userTransactionData.remove(username);
            UserSessionManager.endUserTransaction(username);
            System.out.println("Transaction committed for user: " + username);

        } catch (Exception e) {
            System.out.println("Commit failed: " + e.getMessage());
            rollback(username);
        }
    }

    /**
     * Rolls back the user's transaction, discarding all changes.
     */
    public static void rollback(String username) {
        if (!userTransactionData.containsKey(username)) {
            System.out.println("No transaction in progress for user: " + username);
            return;
        }

        LockManager.releaseAllLocks(username);

        userTransactionData.remove(username);
        UserSessionManager.endUserTransaction(username);
        System.out.println("Transaction rolled back for user: " + username);
    }

    /**
     * Adds an INSERT operation to the user's transaction queue.
     */
    public static void addInsert(String username, String tableName, String[] values) {
        checkTransaction(username);

        if (!LockManager.acquireWriteLock(tableName, username)) {
            throw new RuntimeException("User " + username + " cannot INSERT - lock conflict");
        }

        queueOperation(username, tableName, new Object[]{INSERT_OPERATION, values});
        System.out.println("INSERT queued by " + username + " for " + tableName);
    }

    /**
     * Adds a DELETE operation to the user's transaction queue.
     */
    public static void addDelete(String username, String tableName, String column, String value) {
        checkTransaction(username);

        if (!LockManager.acquireWriteLock(tableName, username)) {
            throw new RuntimeException("User " + username + " cannot DELETE - lock conflict");
        }

        queueOperation(username, tableName, new Object[]{DELETE_OPERATION, column, value});
        System.out.println("DELETE queued by " + username + " for " + tableName);
    }

    /**
     * Adds an UPDATE operation to the user's transaction queue.
     */
    public static void addUpdate(String username, String tableName, String setCol, String setVal,
                                 String whereCol, String whereVal) {
        checkTransaction(username);

        if (!LockManager.acquireWriteLock(tableName, username)) {
            throw new RuntimeException("User " + username + " cannot UPDATE - lock conflict");
        }

        queueOperation(username, tableName, new Object[]{UPDATE_OPERATION, setCol, setVal, whereCol, whereVal});
        System.out.println("UPDATE queued by " + username + " for " + tableName);
    }

    private static void checkTransaction(String username) {
        if (!userTransactionData.containsKey(username)) {
            throw new RuntimeException("No transaction for user: " + username);
        }
    }

    private static void queueOperation(String username, String tableName, Object[] operation) {
        Map<String, List<Object[]>> userData = userTransactionData.get(username);
        userData.computeIfAbsent(tableName, k -> new ArrayList<>()).add(operation);
    }

    /**
     * Checks if a user has an active transaction.
     */
    public static boolean isUserInTransaction(String username) {
        return userTransactionData.containsKey(username);
    }

    /**
     * Switches the current active user to the specified username.
     */
    public static void switchUser(String username) {
        if (userTransactionData.containsKey(username)) {
            currentActiveUser = username;
            System.out.println("Switched to user: " + username);
        } else {
            System.out.println("User " + username + " has no active transaction");
        }
    }

    /**
     * Gets the current active user.
     */
    public static String getCurrentUser() {
        return currentActiveUser;
    }
}

