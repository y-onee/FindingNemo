package main.shared.audit;

import java.io.*;
import main.shared.transaction.UserSessionManager;

/**
 * Provides audit log query functionality with administrative access control.
 * Only users with 'admin' privileges can access audit logs.
 *
 * @author Saayonee Dhepe
 * @version 1.1
 */
public class AuditQuery {

    private static final String AUDIT_FILE = "audit.csv";
    private static final String ADMIN_USERNAME = "admin";

    /**
     * Checks if the current user has administrative privileges.
     */
    public static boolean isAdmin() {
        String currentUser = UserSessionManager.getCurrentActiveUser();
        return ADMIN_USERNAME.equals(currentUser);
    }

    /**
     * Displays all audit logs from the audit file.
     */
    public static void showAuditLogs() throws IOException {
        if (!isAdmin()) {
            System.out.println("ERROR: Admin access required");
            return;
        }

        File file = new File(AUDIT_FILE);
        if (!file.exists()) {
            System.out.println("No audit logs found");
            return;
        }

        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String line;
            System.out.println("=== AUDIT LOGS (Admin Only) ===");

            while ((line = reader.readLine()) != null) {
                System.out.println(line);
            }
        }
    }

    /**
     * Searches audit logs for entries related to a specific username.
     */
    public static void searchLogs(String username) throws IOException {
        if (!isAdmin()) {
            System.out.println("ERROR: Admin access required");
            return;
        }

        File file = new File(AUDIT_FILE);
        if (!file.exists()) {
            System.out.println("No audit logs found");
            return;
        }

        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String line;
            int count = 0;

            if ((line = reader.readLine()) != null) {
                System.out.println("=== LOGS FOR: " + username + " ===");
                System.out.println(line);
                System.out.println("------------------");
            }

            while ((line = reader.readLine()) != null) {
                if (line.contains(username)) {
                    System.out.println(line);
                    count++;
                }
            }

            System.out.println("Found " + count + " entries for " + username);
        }
    }
}

