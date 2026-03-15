package main.shared.transaction;

import java.util.*;

/**
 * Manages user sessions and tracks active transactions for multi-user database operations.
 * Maintains state of currently active users and their transaction status.
 * @author Saayonee Dhepe
 * @version 1.3
 */
public class UserSessionManager {
    private static final Map<String, Boolean> activeUsers = new HashMap<>();
    private static String currentActiveUser = null;

    /**
     * Starts a transaction for the specified user and sets them as current active user.
     */
    public static void startUserTransaction(String username) {
        activeUsers.put(username, true);
        currentActiveUser = username;
    }

    /**
     * Ends the transaction for the specified user and clears current user if applicable.
     */
    public static void endUserTransaction(String username) {
        activeUsers.put(username, false);
        if (username.equals(currentActiveUser)) {
            currentActiveUser = null;
        }
    }

    /**
     * Gets all users who currently have active transactions.
     */
    public static Set<String> getActiveUsers() {
        Set<String> active = new HashSet<>();
        for (Map.Entry<String, Boolean> entry : activeUsers.entrySet()) {
            if (entry.getValue()) {
                active.add(entry.getKey());
            }
        }
        return active;
    }

    /**
     * Sets the current active user for the session.
     */
    public static void setCurrentActiveUser(String username) {
        currentActiveUser = username;
    }

    /**
     * Gets the current active user in the session.
     */
    public static String getCurrentActiveUser() {
        return currentActiveUser;
    }

    /**
     * Displays all users with active transactions and indicates the current user.
     */
    public static void showActiveUsers() {
        Set<String> activeUsers = getActiveUsers();
        if (activeUsers.isEmpty()) {
            System.out.println("No users with active transactions");
        } else {
            System.out.println("Users with active transactions:");
            for (String user : activeUsers) {
                String current = user.equals(currentActiveUser) ? " (current)" : "";
                System.out.println("- " + user + current);
            }
        }
    }
}

