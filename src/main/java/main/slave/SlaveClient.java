package main.slave;

import main.shared.database.Query;

import java.util.Scanner;

/**
 * Simple CLI client for directly accessing a Slave Node's database.
 * This is for local testing/administration of a single node.
 * 
 * @author Storage Node Implementation
 * @version 1.0
 */
public class SlaveClient {
    
    /**
     * Main entry point for the Slave Node CLI client.
     */
    public static void main(String[] args) {
        Scanner sc = new Scanner(System.in);
        
        System.out.println("=== SLAVE NODE CLI CLIENT ===");
        System.out.println("Direct access to local database.");
        System.out.println("Type 'h' for help, 'q' to quit.");
        System.out.println();
        
        while (true) {
            System.out.print("Slave> ");
            String input = sc.nextLine().trim();
            
            if (input.equals("q")) {
                System.out.println("Exiting...");
                break;
            }
            
            if (input.equals("h")) {
                showHelp();
                continue;
            }
            
            // Process basic commands directly
            try {
                processCommand(input);
            } catch (Exception e) {
                System.out.println("Error: " + e.getMessage());
            }
        }
        
        sc.close();
    }
    
    private static void processCommand(String input) {
        String upper = input.toUpperCase();
        
        if (upper.equals("SHOW DATABASES")) {
            Query.showDatabase();
        } else if (upper.startsWith("CREATE DATABASE ")) {
            String dbName = input.split(" ")[2];
            Query.createDatabase(dbName);
        } else if (upper.startsWith("USE DATABASE ")) {
            String dbName = input.split(" ")[2];
            Query.useDatabase(dbName);
        } else if (upper.equals("SHOW TABLES")) {
            Query.showTables();
        } else if (upper.startsWith("CREATE TABLE ")) {
            // Parse table name and columns
            int openParen = input.indexOf('(');
            int closeParen = input.indexOf(')');
            if (openParen != -1 && closeParen != -1) {
                String tableName = input.substring(13, openParen).trim();
                String columnPart = input.substring(openParen + 1, closeParen);
                String[] columns = columnPart.split(",");
                Query.createTable(tableName, columns);
            } else {
                System.out.println("Syntax error: CREATE TABLE requires (columns)");
            }
        } else if (upper.startsWith("SELECT * FROM ")) {
            String tableName = input.split(" ")[3];
            Query.selectAllFromTable(tableName);
        } else {
            System.out.println("Unknown or unsupported command. Type 'h' for help.");
        }
    }
    
    private static void showHelp() {
        System.out.println("\n=== Slave Node CLI Help ===");
        System.out.println("SHOW DATABASES           - List databases");
        System.out.println("CREATE DATABASE <name>   - Create database");
        System.out.println("USE DATABASE <name>      - Select database");
        System.out.println("SHOW TABLES              - List tables");
        System.out.println("CREATE TABLE name (cols) - Create table");
        System.out.println("SELECT * FROM <table>    - Query table");
        System.out.println("h                        - Show help");
        System.out.println("q                        - Quit");
        System.out.println("============================\n");
    }
}

