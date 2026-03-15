package main.shared.database;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.regex.Pattern;
import main.shared.transaction.TransactionManager;
import main.shared.transaction.UserSessionManager;
import main.shared.transaction.LockManager;
import main.shared.audit.AuditQuery;

/**
 * Executes SQL commands on Slave nodes.
 * In the new architecture, Slaves only handle TABLE operations.
 * Database management is handled by the Master.
 * 
 * Commands are received with database context: __DB:dbname__ COMMAND
 * 
 * @author Storage Node Implementation
 * @version 2.0 - Master/Slave architecture
 */
public class SQLExecutor {
    
    private static final PrintStream originalOut = System.out;
    private static final PrintStream originalErr = System.err;
    
    /**
     * Executes a SQL command and returns the result as a string.
     * Parses database context from command prefix if present.
     */
    public static String executeSQL(String sql) {
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        ByteArrayOutputStream errorStream = new ByteArrayOutputStream();
        PrintStream printStream = new PrintStream(outputStream);
        PrintStream errorPrintStream = new PrintStream(errorStream);
        
        try {
            System.setOut(printStream);
            System.setErr(errorPrintStream);
            
            // Parse database context and actual command
            String[] parsed = parseDatabaseContext(sql.trim());
            String database = parsed[0];
            String actualCommand = parsed[1];
            
            // Set database context for Query operations
            if (database != null) {
                Query.useDatabaseDirect(database);
            }
            
            executeCommand(actualCommand);
            
            String output = outputStream.toString();
            String errorOutput = errorStream.toString();
            
            System.setOut(originalOut);
            System.setErr(originalErr);
            
            StringBuilder result = new StringBuilder();
            if (!output.isEmpty()) {
                result.append(output.trim());
            }
            if (!errorOutput.isEmpty()) {
                if (result.length() > 0) {
                    result.append("\n");
                }
                result.append("ERROR: ").append(errorOutput.trim());
            }
            
            String finalResult = result.toString();
            return finalResult.isEmpty() ? "OK" : finalResult;
            
        } catch (Exception e) {
            System.setOut(originalOut);
            System.setErr(originalErr);
            
            String output = outputStream.toString();
            String errorOutput = errorStream.toString();
            
            StringBuilder errorMsg = new StringBuilder();
            if (!output.isEmpty()) {
                errorMsg.append(output.trim());
            }
            if (!errorOutput.isEmpty()) {
                if (errorMsg.length() > 0) {
                    errorMsg.append("\n");
                }
                errorMsg.append(errorOutput.trim());
            }
            
            if (errorMsg.length() > 0) {
                errorMsg.append("\n");
            }
            errorMsg.append("EXCEPTION: ").append(e.getClass().getSimpleName());
            String exceptionMessage = e.getMessage();
            if (exceptionMessage != null && !exceptionMessage.isEmpty()) {
                errorMsg.append(" - ").append(exceptionMessage);
            }
            
            StackTraceElement[] stackTrace = e.getStackTrace();
            if (stackTrace.length > 0) {
                errorMsg.append("\nStack trace: ");
                int maxTraceLines = Math.min(5, stackTrace.length);
                for (int i = 0; i < maxTraceLines; i++) {
                    errorMsg.append("\n  at ").append(stackTrace[i]);
                }
                if (stackTrace.length > maxTraceLines) {
                    errorMsg.append("\n  ... (").append(stackTrace.length - maxTraceLines).append(" more lines)");
                }
            }
            
            Throwable cause = e.getCause();
            if (cause != null) {
                errorMsg.append("\nCaused by: ").append(cause.getClass().getSimpleName());
                String causeMessage = cause.getMessage();
                if (causeMessage != null && !causeMessage.isEmpty()) {
                    errorMsg.append(" - ").append(causeMessage);
                }
            }
            
            return errorMsg.toString();
        }
    }
    
    /**
     * Parses database context from command.
     * Format: __DB:dbname__ COMMAND
     * 
     * @return [database, actualCommand] where database may be null
     */
    private static String[] parseDatabaseContext(String sql) {
        // Handle database deletion command
        if (sql.startsWith("__DELETE_DB:")) {
            int endIdx = sql.indexOf("__", 12);
            if (endIdx > 0) {
                String dbName = sql.substring(12, endIdx);
                Query.deleteDatabaseTables(dbName);
                return new String[]{null, "OK"};
            }
        }
        
        // Handle normal database context
        if (sql.startsWith("__DB:")) {
            int endIdx = sql.indexOf("__ ");
            if (endIdx > 0) {
                String database = sql.substring(5, endIdx);
                String command = sql.substring(endIdx + 3);
                return new String[]{database, command};
            }
        }
        
        return new String[]{null, sql};
    }
    
    private static int indexOfIgnoreCase(String text, String search) {
        Pattern pattern = Pattern.compile(Pattern.quote(search), Pattern.CASE_INSENSITIVE);
        java.util.regex.Matcher matcher = pattern.matcher(text);
        if (matcher.find()) {
            return matcher.start();
        }
        return -1;
    }
    
    private static void executeCommand(String input) throws Exception {
        String inputUpper = input.toUpperCase();
        
        // Handle internal OK response (from deleteDatabaseTables)
        if (input.equals("OK")) {
            System.out.println("OK");
            return;
        }
        
        if (input.equals("q") || input.equalsIgnoreCase("EXIT")) {
            System.out.println("Exiting...");
            return;
        }
        
        if (input.equals("h") || input.equalsIgnoreCase("HELP")) {
            showHelp();
            return;
        }
        
        // NOTE: Database-level operations (CREATE/DELETE/USE DATABASE, SHOW DATABASES)
        // are now handled by Master. Slaves only handle table operations.
        
        if (inputUpper.equals("SHOW DATABASES")) {
            System.out.println("ERROR: Database operations are managed by Master. Use Master node for SHOW DATABASES.");
            return;
        }
        
        if (inputUpper.startsWith("CREATE DATABASE") || 
            inputUpper.startsWith("DELETE DATABASE") || 
            inputUpper.startsWith("USE DATABASE")) {
            System.out.println("ERROR: Database operations are managed by Master. Connect to Master node.");
            return;
        }
        
        if (inputUpper.startsWith("CREATE TABLE")) {
            if (Query.getCurrentDatabaseName() == null) {
                System.out.println("No Database selected. Please 'USE DATABASE' before proceeding");
                return;
            }
            String[] parts = input.split(" ", 4);
            if (parts.length < 3) {
                System.out.println("Syntax error: CREATE TABLE command requires a table name");
                return;
            }
            String tableName = parts[2];
            
            int openParenthesis = input.indexOf('(');
            int closeParenthesis = input.indexOf(')');
            
            if (openParenthesis == -1 || closeParenthesis == -1) {
                System.out.println("Syntax error: CREATE TABLE requires column definitions in parentheses");
                return;
            }
            
            String columnPart = input.substring(openParenthesis + 1, closeParenthesis).trim();
            if (columnPart.isEmpty()) {
                System.out.println("Syntax error: CREATE TABLE requires at least one column");
                return;
            }
            String[] columns = columnPart.split(",");
            
            Query.createTable(tableName, columns);
            return;
        }
        
        if (inputUpper.startsWith("SHOW TABLES")) {
            Query.showTables();
            return;
        }
        
        if (inputUpper.startsWith("INSERT INTO")) {
            String[] parts = input.split(" ");
            if (parts.length < 4) {
                System.out.println("Syntax error: INSERT INTO command requires table name and VALUES clause");
                return;
            }
            String tableName = input.split(" ")[2];
            
            int start = input.indexOf('(');
            int end = input.indexOf(')');
            
            if (start == -1 || end == -1) {
                System.out.println("Syntax error: INSERT INTO requires values in parentheses");
                return;
            }
            
            String valuesStr = input.substring(start + 1, end).trim();
            if (valuesStr.isEmpty()) {
                System.out.println("Syntax error: INSERT INTO requires at least one value");
                return;
            }
            String[] values = valuesStr.split(",");
            
            for (int i = 0; i < values.length; i++) {
                values[i] = values[i].trim();
            }
            
            if (Query.tableExists(tableName)) {
                Query.insertColumns(values, tableName);
            } else {
                System.out.println("Table " + tableName + " doesn't exist.");
            }
            return;
        }
        
        if (inputUpper.startsWith("DROP TABLE")) {
            String[] parts = input.split(" ", 3);
            if (parts.length < 3) {
                System.out.println("Syntax error: DROP TABLE command requires a table name");
                return;
            }
            String tableName = parts[2];
            Query.deleteTable(tableName);
            return;
        }
        
        if (inputUpper.startsWith("TRUNCATE TABLE")) {
            String[] parts = input.split(" ", 3);
            if (parts.length < 3) {
                System.out.println("Syntax error: TRUNCATE TABLE command requires a table name");
                return;
            }
            String tableName = parts[2];
            Query.truncateTable(tableName);
            return;
        }
        
        if (inputUpper.startsWith("DELETE FROM")) {
            String[] parts = input.split(" ");
            if (parts.length < 4) {
                System.out.println("Syntax error: DELETE FROM command requires table name and WHERE clause");
                return;
            }
            String tableName = parts[2];
            int whereIndex = indexOfIgnoreCase(input, "WHERE");
            if (whereIndex == -1) {
                System.out.println("Syntax error: DELETE FROM requires WHERE clause");
                return;
            }
            String condition = input.substring(whereIndex + 5).trim();
            String[] conditions = condition.split("=");
            
            if (conditions.length != 2) {
                System.out.println("Syntax error: WHERE clause must be in format column=value");
                return;
            }
            String columnName = conditions[0].trim();
            String conditionValue = conditions[1].trim();
            Query.deleteFromTable(tableName, columnName, conditionValue);
            return;
        }
        
        if (inputUpper.startsWith("UPDATE")) {
            String[] parts = input.split(" ");
            if (parts.length < 4) {
                System.out.println("Syntax error: UPDATE command requires table name, SET and WHERE clauses");
                return;
            }
            String tableName = parts[1];
            
            int setIndex = indexOfIgnoreCase(input, "SET");
            int whereIndex = indexOfIgnoreCase(input, "WHERE");
            
            if (setIndex == -1 || whereIndex == -1) {
                System.out.println("Syntax error: UPDATE requires both SET and WHERE clauses");
                return;
            }
            
            String setPart = input.substring(setIndex + 3, whereIndex).trim();
            String wherePart = input.substring(whereIndex + 5).trim();
            
            String[] setConditions = setPart.split("=");
            String[] whereConditions = wherePart.split("=");
            
            if (setConditions.length != 2 || whereConditions.length != 2) {
                System.out.println("Syntax error: SET and WHERE clauses must be in format column=value");
                return;
            }
            String setColumn = setConditions[0].trim();
            String setValue = setConditions[1].trim();
            String whereColumn = whereConditions[0].trim();
            String whereValue = whereConditions[1].trim();
            
            Query.updateTable(tableName, setColumn, setValue, whereColumn, whereValue);
            return;
        }
        
        if (inputUpper.startsWith("SELECT * FROM")) {
            String[] parts = input.split(" ");
            if (parts.length < 4) {
                System.out.println("Syntax error: SELECT * FROM command requires a table name");
                return;
            }
            String tableName = parts[3];
            Query.selectAllFromTable(tableName);
            return;
        }
        
        if (inputUpper.startsWith("SELECT") && inputUpper.contains("FROM") && inputUpper.contains("WHERE")) {
            try {
                int selectIndex = indexOfIgnoreCase(input, "SELECT");
                String afterSelect = input.substring(selectIndex + 6).trim();
                String[] parts = afterSelect.split("(?i)FROM");
                
                if (parts.length < 2) {
                    System.out.println("Syntax error: SELECT command requires FROM clause");
                    return;
                }
                
                String columnsPart = parts[0].trim();
                if (columnsPart.isEmpty()) {
                    System.out.println("Syntax error: SELECT requires at least one column");
                    return;
                }
                String rest = parts[1].trim();
                
                String[] tableAndWhere = rest.split("(?i)WHERE");
                if (tableAndWhere.length < 2) {
                    System.out.println("Syntax error: SELECT command requires WHERE clause");
                    return;
                }
                String tableName = tableAndWhere[0].trim();
                String condition = tableAndWhere[1].trim();
                
                String[] columns = columnsPart.split(",");
                String[] conditionParts = condition.split("=");
                
                if (conditionParts.length != 2) {
                    System.out.println("Syntax error: WHERE clause must be in format column=value");
                    return;
                }
                String whereColumn = conditionParts[0].trim();
                String whereValue = conditionParts[1].trim();
                
                Query.selectColumnsWithCondition(tableName, columns, whereColumn, whereValue);
                return;
            } catch (Exception e) {
                System.out.println("Syntax error: Invalid SELECT syntax. Use: SELECT col1, col2 FROM table WHERE col=value");
                return;
            }
        }
        
        if (inputUpper.startsWith("BEGIN TRANSACTION AS")) {
            String[] parts = input.split("(?i)AS");
            if (parts.length < 2) {
                System.out.println("Syntax error: BEGIN TRANSACTION AS command requires a username");
                return;
            }
            String userName = parts[1].trim();
            if (userName.isEmpty()) {
                System.out.println("Syntax error: BEGIN TRANSACTION AS requires a non-empty username");
                return;
            }
            TransactionManager.beginTransactionAsUser(userName);
            return;
        }
        
        if (inputUpper.startsWith("COMMIT AS")) {
            String[] parts = input.split("(?i)AS");
            if (parts.length < 2) {
                System.out.println("Syntax error: COMMIT AS command requires a username");
                return;
            }
            String userName = parts[1].trim();
            if (userName.isEmpty()) {
                System.out.println("Syntax error: COMMIT AS requires a non-empty username");
                return;
            }
            TransactionManager.commit(userName);
            return;
        }
        
        if (inputUpper.startsWith("ROLLBACK AS")) {
            String[] parts = input.split("(?i)AS");
            if (parts.length < 2) {
                System.out.println("Syntax error: ROLLBACK AS command requires a username");
                return;
            }
            String userName = parts[1].trim();
            if (userName.isEmpty()) {
                System.out.println("Syntax error: ROLLBACK AS requires a non-empty username");
                return;
            }
            TransactionManager.rollback(userName);
            return;
        }
        
        if (inputUpper.startsWith("USE USER")) {
            String[] parts = input.split(" ");
            if (parts.length < 3) {
                System.out.println("Syntax error: USE USER command requires a username");
                return;
            }
            String userName = parts[2].trim();
            if (userName.isEmpty()) {
                System.out.println("Syntax error: USE USER requires a non-empty username");
                return;
            }
            TransactionManager.switchUser(userName);
            return;
        }
        
        if (inputUpper.equals("SHOW ACTIVE USERS")) {
            UserSessionManager.showActiveUsers();
            return;
        }
        
        if (inputUpper.equals("SHOW LOCKS")) {
            LockManager.showLockStatus();
            return;
        }
        
        if (inputUpper.equals("SHOW CURRENT USER")) {
            String currentUser = TransactionManager.getCurrentUser();
            if (currentUser != null) {
                System.out.println("Current user: " + currentUser);
            } else {
                System.out.println("No user currently selected");
            }
            return;
        }
        
        if (inputUpper.equals("BEGIN TRANSACTION")) {
            String currentUser = TransactionManager.getCurrentUser();
            if (currentUser != null) {
                TransactionManager.beginTransactionAsUser(currentUser);
            } else {
                System.out.println("No user selected. Please use 'USE USER username' first or 'BEGIN TRANSACTION AS username'");
            }
            return;
        }
        
        if (inputUpper.equals("COMMIT")) {
            String currentUser = TransactionManager.getCurrentUser();
            if (currentUser != null) {
                TransactionManager.commit(currentUser);
            } else {
                System.out.println("No user selected. Please use 'USE USER username' first or 'COMMIT AS username'");
            }
            return;
        }
        
        if (inputUpper.equals("ROLLBACK")) {
            String currentUser = TransactionManager.getCurrentUser();
            if (currentUser != null) {
                TransactionManager.rollback(currentUser);
            } else {
                System.out.println("No user selected. Please use 'USE USER username' first or 'ROLLBACK AS username'");
            }
            return;
        }
        
        if (inputUpper.equals("SHOW AUDIT LOGS")) {
            AuditQuery.showAuditLogs();
            return;
        }
        
        if (inputUpper.startsWith("SHOW LOGS FOR")) {
            String[] parts = input.split("(?i)FOR");
            if (parts.length < 2) {
                System.out.println("Syntax error: SHOW LOGS FOR command requires a username");
                return;
            }
            String username = parts[1].trim();
            if (username.isEmpty()) {
                System.out.println("Syntax error: SHOW LOGS FOR requires a non-empty username");
                return;
            }
            AuditQuery.searchLogs(username);
            return;
        }
        
        System.out.println("Unknown command: " + input);
        System.out.println("Type 'h' or 'HELP' for help");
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
        
        System.out.println("\nMulti-User Transaction Operations:");
        System.out.println("  BEGIN TRANSACTION AS <user>       - Start transaction for specific user");
        System.out.println("  COMMIT AS <user>                  - Commit transaction for user");
        System.out.println("  ROLLBACK AS <user>                - Rollback transaction for user");
        System.out.println("  USE USER <user>                   - Switch to different user");
        System.out.println("  SHOW ACTIVE USERS                 - Show users with active transactions");
        System.out.println("  SHOW LOCKS                        - Show current lock status");
        System.out.println("  SHOW CURRENT USER                 - Show currently active user");
        
        System.out.println("\nGeneral:");
        System.out.println("  h or HELP                         - Show this help");
        System.out.println("  EXIT                              - Exit");
        System.out.println("=================================");
    }
}

