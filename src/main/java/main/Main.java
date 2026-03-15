package main;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.Scanner;
import main.shared.auth.Authenticator;
import main.shared.auth.Authentication;
import main.shared.auth.Logging;
import main.shared.database.Query;
import main.shared.transaction.TransactionManager;
import main.shared.transaction.LockManager;
import main.shared.transaction.UserSessionManager;
import main.shared.audit.AuditQuery;

/**
 * Main entry point for the Java DBMS application.
 * Handles user authentication and provides a terminal interface for database operations.
 * 
 * NOTE: For distributed setup, use main.master.Master as the front door instead.
 * This class can be used for direct node access or legacy purposes.
 *
 * @author Saayonee Dhepe
 * @version 1.14
 */
public class Main {

    /**
     * Main method that starts the DBMS application.
     */
    public static void main(String[] args) throws IOException {
        Authenticator auth = new Authentication();
        Scanner sc = new Scanner(System.in);

        while (true) {
            System.out.println("\nHello! Welcome to Java DBMS!");
            System.out.println("1. Log in");
            System.out.println("2. Sign Up");
            System.out.println("3. Forgot Password?");
            System.out.println("4. Exit");
            System.out.print("Choose an option: ");

            int userChoice = sc.nextInt();
            sc.nextLine();

            switch (userChoice) {
                case 1:
                    handleLogin(auth, sc);
                    break;
                case 2:
                    handleSignUp(auth, sc);
                    break;
                case 4:
                    System.out.println("Goodbye!");
                    sc.close();
                    return;
                case 3:
                    handleForgot(auth, sc);
                    break;
                default:
                    System.out.println("Invalid choice! Please try again.");
            }
        }
    }

    private static void handleLogin(Authenticator auth, Scanner sc) throws IOException {
        System.out.print("Enter your Username: ");
        String username = sc.nextLine();
        System.out.print("Enter your Password: ");
        String password = sc.nextLine();

        boolean success = auth.userLogin(username, password);
        if(success) {
            Logging.auditRecord(username, "login_success");
            System.out.println("Welcome to the DBMS Terminal.\nPress q to exit\nPress h for help");
            dbTerminal(auth, sc, username);
        }
        else{
            Logging.auditRecord(username, "login_failure");
        }
    }

    private static void handleSignUp(Authenticator auth, Scanner sc) {
        System.out.print("Enter your Username: ");
        String newUser = sc.nextLine();
        System.out.print("Enter your Password: ");
        String newPassword = sc.nextLine();
        System.out.print("Enter Security Question: ");
        String securityQuestion = sc.nextLine();
        System.out.print("Enter Security Answer: ");
        String securityAnswer = sc.nextLine();

        auth.registerUser(newUser, newPassword, securityQuestion, securityAnswer);
    }

    private static void handleForgot(Authenticator auth, Scanner sc) throws FileNotFoundException {
        System.out.print("Password Recovery");
        auth.passwordRecovery();
    }

    private static void showHelp() {
        System.out.println("\n=== DBMS Commands Help ===");
        System.out.println("Database Operations:");
        System.out.println("  SHOW DATABASES                    - List all databases");
        System.out.println("  CREATE DATABASE <name>            - Create a new database");
        System.out.println("  DELETE DATABASE <name>            - Delete a database");
        System.out.println("  USE DATABASE <name>               - Select a database to use");

        System.out.println("\nTable Operations:");
        System.out.println("  SHOW TABLES                       - List all tables in current database");
        System.out.println("  CREATE TABLE <name> (col1, col2)  - Create a new table");
        System.out.println("  DROP TABLE <name>                 - Delete a table");
        System.out.println("  TRUNCATE TABLE <name>             - Remove all data from table");

        System.out.println("\nData Operations:");
        System.out.println("  INSERT INTO <table> VALUES (val1, val2) - Insert data");
        System.out.println("  SELECT * FROM <table>                    - Select all data");
        System.out.println("  SELECT col1, col2 FROM <table> WHERE col=value - Select specific data");
        System.out.println("  UPDATE <table> SET col=val WHERE col=val - Update data");
        System.out.println("  DELETE FROM <table> WHERE col=val        - Delete data");

        System.out.println("\nTransaction Operations:");
        System.out.println("  BEGIN TRANSACTION AS <user>       - Start transaction");
        System.out.println("  COMMIT AS <user>                  - Commit transaction");
        System.out.println("  ROLLBACK AS <user>                - Rollback transaction");

        System.out.println("\nGeneral:");
        System.out.println("  h                                 - Show this help");
        System.out.println("  q                                 - Exit terminal");
        System.out.println("=================================");
    }

    private static void dbTerminal(Authenticator auth, Scanner sc, String loggedInUser) throws IOException {
        UserSessionManager.setCurrentActiveUser(loggedInUser);

        while(true) {
            String currentActiveUser = UserSessionManager.getCurrentActiveUser();
            String userPrompt = currentActiveUser != null ? "[" + currentActiveUser + "]" : "";
            System.out.print(userPrompt + " DBMS> ");

            String input = sc.nextLine().trim();

            if(input.equals("q")) {
                System.out.println("Exiting Terminal...");
                if (currentActiveUser != null) {
                    LockManager.releaseAllLocks(currentActiveUser);
                }
                break;
            }

            else if(input.equals("h")) {
                showHelp();
            }

            else if(input.equals("SHOW DATABASES")) {
                Query.showDatabase();
            }

            else if(input.startsWith("CREATE DATABASE")) {
                String[] parts = input.split(" ", 4);
                if(parts.length < 3) {
                    System.out.println("Syntax error: CREATE DATABASE command requires a database name");
                    continue;
                }
                String databaseName = parts[2];
                Query.createDatabase(databaseName);
            }

            else if(input.startsWith("DELETE DATABASE")) {
                String[] parts = input.split(" ", 4);
                if(parts.length < 3) {
                    System.out.println("Syntax error: DELETE DATABASE command requires a database name");
                    continue;
                }
                String databaseName = parts[2];
                System.out.println("Deleted Database " + databaseName);
                Query.deleteDatabase(databaseName);
            }

            else if(input.startsWith("USE DATABASE")) {
                String[] parts = input.split(" ", 4);
                if(parts.length < 3) {
                    System.out.println("Syntax error: USE DATABASE command requires a database name");
                    continue;
                }
                String databaseName = parts[2];
                Query.useDatabase(databaseName);
            }

            else if(input.startsWith("CREATE TABLE")) {
                if(Query.getCurrentDatabaseName() == null) {
                    System.out.println("No Database selected. Please 'USE DATABASE' before proceeding");
                    continue;
                }
                String[] parts = input.split(" ", 4);
                if(parts.length < 3) {
                    System.out.println("Syntax error: CREATE TABLE command requires a table name");
                    continue;
                }
                String tableName = parts[2];

                int openParenthesis = input.indexOf('(');
                int closeParenthesis = input.indexOf(')');

                if(openParenthesis == -1 || closeParenthesis == -1) {
                    System.out.println("Syntax error: CREATE TABLE requires column definitions in parentheses");
                    continue;
                }

                String columnPart = input.substring(openParenthesis + 1, closeParenthesis).trim();
                if (columnPart.isEmpty()) {
                    System.out.println("Syntax error: CREATE TABLE requires at least one column");
                    continue;
                }
                String[] columns = columnPart.split(",");

                Query.createTable(tableName, columns);
            }

            else if(input.startsWith("SHOW TABLES")) {
                Query.showTables();
            }

            else if(input.startsWith("INSERT INTO")) {
                String[] parts = input.split(" ");
                if (parts.length < 4) {
                    System.out.println("Syntax error: INSERT INTO command requires table name and VALUES clause");
                    continue;
                }
                String tableName = input.split(" ")[2];

                int start = input.indexOf('(');
                int end = input.indexOf(')');

                if(start == -1 || end == -1) {
                    System.out.println("Syntax error: INSERT INTO requires values in parentheses");
                    continue;
                }

                String valuesStr = input.substring(start + 1, end).trim();
                if (valuesStr.isEmpty()) {
                    System.out.println("Syntax error: INSERT INTO requires at least one value");
                    continue;
                }
                String[] values = valuesStr.split(",");

                for(int i = 0; i < values.length; i++) {
                    values[i] = values[i].trim();
                }

                if(Query.tableExists(tableName)){
                    Query.insertColumns(values, tableName);
                } else {
                    System.out.println("Table " + tableName + " doesn't exist.");
                }
            }

            else if(input.startsWith("DROP TABLE")) {
                String[] parts = input.split(" ", 3);
                if (parts.length < 3) {
                    System.out.println("Syntax error: DROP TABLE command requires a table name");
                    continue;
                }
                String tableName = parts[2];
                Query.deleteTable(tableName);
            }

            else if(input.startsWith("TRUNCATE TABLE")) {
                String[] parts = input.split(" ", 3);
                if (parts.length < 3) {
                    System.out.println("Syntax error: TRUNCATE TABLE command requires a table name");
                    continue;
                }
                String tableName = parts[2];
                Query.truncateTable(tableName);
            }

            else if(input.startsWith("DELETE FROM")) {
                String[] parts = input.split(" ");
                if(parts.length < 4) {
                    System.out.println("Syntax error: DELETE FROM command requires table name and WHERE clause");
                    continue;
                }
                String tableName = parts[2];
                if (!input.contains("WHERE")) {
                    System.out.println("Syntax error: DELETE FROM requires WHERE clause");
                    continue;
                }
                String condition = input.substring(input.indexOf("WHERE") + 5).trim();
                String[] conditions = condition.split("=");

                if (conditions.length != 2) {
                    System.out.println("Syntax error: WHERE clause must be in format column=value");
                    continue;
                }
                String columnName = conditions[0].trim();
                String conditionValue = conditions[1].trim();
                Query.deleteFromTable(tableName, columnName, conditionValue);
            }

            else if(input.startsWith("UPDATE")) {
                String[] parts = input.split(" ");
                if(parts.length < 4) {
                    System.out.println("Syntax error: UPDATE command requires table name, SET and WHERE clauses");
                    continue;
                }
                String tableName = parts[1];

                int setIndex = input.indexOf("SET");
                int whereIndex = input.indexOf("WHERE");

                if(setIndex == -1 || whereIndex == -1) {
                    System.out.println("Syntax error: UPDATE requires both SET and WHERE clauses");
                    continue;
                }

                String setPart = input.substring(setIndex + 3, whereIndex).trim();
                String wherePart = input.substring(whereIndex + 5).trim();

                String[] setConditions = setPart.split("=");
                String[] whereConditions = wherePart.split("=");

                if(setConditions.length != 2 || whereConditions.length != 2) {
                    System.out.println("Syntax error: SET and WHERE clauses must be in format column=value");
                    continue;
                }
                String setColumn = setConditions[0].trim();
                String setValue = setConditions[1].trim();
                String whereColumn = whereConditions[0].trim();
                String whereValue = whereConditions[1].trim();

                Query.updateTable(tableName, setColumn, setValue, whereColumn, whereValue);
            }

            else if(input.startsWith("SELECT * FROM")) {
                String[] parts = input.split(" ");
                if(parts.length < 4) {
                    System.out.println("Syntax error: SELECT * FROM command requires a table name");
                    continue;
                }
                String tableName = parts[3];
                Query.selectAllFromTable(tableName);
            }

            else if(input.startsWith("SELECT") && input.contains("FROM") && input.contains("WHERE")) {
                try {
                    String afterSelect = input.substring("SELECT".length()).trim();
                    String[] parts = afterSelect.split("FROM");

                    if (parts.length < 2) {
                        System.out.println("Syntax error: SELECT command requires FROM clause");
                        continue;
                    }

                    String columnsPart = parts[0].trim();
                    if (columnsPart.isEmpty()) {
                        System.out.println("Syntax error: SELECT requires at least one column");
                        continue;
                    }
                    String rest = parts[1].trim();

                    String[] tableAndWhere = rest.split("WHERE");
                    if (tableAndWhere.length < 2) {
                        System.out.println("Syntax error: SELECT command requires WHERE clause");
                        continue;
                    }
                    String tableName = tableAndWhere[0].trim();
                    String condition = tableAndWhere[1].trim();

                    String[] columns = columnsPart.split(",");
                    String[] conditionParts = condition.split("=");

                    if (conditionParts.length != 2) {
                        System.out.println("Syntax error: WHERE clause must be in format column=value");
                        continue;
                    }
                    String whereColumn = conditionParts[0].trim();
                    String whereValue = conditionParts[1].trim();

                    Query.selectColumnsWithCondition(tableName, columns, whereColumn, whereValue);
                } catch (Exception e) {
                    System.out.println("Syntax error: Invalid SELECT syntax. Use: SELECT col1, col2 FROM table WHERE col=value");
                }
            }

            else if(input.startsWith("BEGIN TRANSACTION AS")) {
                String[] parts = input.split("AS");
                if(parts.length < 2) {
                    System.out.println("Syntax error: BEGIN TRANSACTION AS command requires a username");
                    continue;
                }
                String userName = parts[1].trim();
                if (userName.isEmpty()) {
                    System.out.println("Syntax error: BEGIN TRANSACTION AS requires a non-empty username");
                    continue;
                }
                TransactionManager.beginTransactionAsUser(userName);
            }

            else if(input.startsWith("COMMIT AS")) {
                String[] parts = input.split("AS");
                if(parts.length < 2) {
                    System.out.println("Syntax error: COMMIT AS command requires a username");
                    continue;
                }
                String userName = parts[1].trim();
                if (userName.isEmpty()) {
                    System.out.println("Syntax error: COMMIT AS requires a non-empty username");
                    continue;
                }
                TransactionManager.commit(userName);
            }

            else if(input.startsWith("ROLLBACK AS")) {
                String[] parts = input.split("AS");
                if(parts.length < 2) {
                    System.out.println("Syntax error: ROLLBACK AS command requires a username");
                    continue;
                }
                String userName = parts[1].trim();
                if (userName.isEmpty()) {
                    System.out.println("Syntax error: ROLLBACK AS requires a non-empty username");
                    continue;
                }
                TransactionManager.rollback(userName);
            }

            else if(input.equals("SHOW AUDIT LOGS")) {
                AuditQuery.showAuditLogs();
            }

            else if(input.startsWith("SHOW LOGS FOR")) {
                String[] parts = input.split("FOR");
                if (parts.length < 2) {
                    System.out.println("Syntax error: SHOW LOGS FOR command requires a username");
                    continue;
                }
                String username = parts[1].trim();
                if (username.isEmpty()) {
                    System.out.println("Syntax error: SHOW LOGS FOR requires a non-empty username");
                    continue;
                }
                AuditQuery.searchLogs(username);
            }

            else {
                System.out.println("Unknown command: " + input);
                System.out.println("Type 'h' for help");
            }
        }
    }
}
