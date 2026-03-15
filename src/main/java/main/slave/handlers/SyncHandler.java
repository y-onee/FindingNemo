package main.slave.handlers;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import main.shared.database.SQLExecutor;
import main.shared.network.HttpUtils;
import main.slave.SlaveSequenceTracker;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * HTTP handler for WAL sync requests.
 * POST /sync - Receives WAL entries from master and replays them.
 * 
 * Request format:
 * {
 *   "database": "db1",
 *   "table": "users", 
 *   "entries": [
 *     {"seq": 1, "sql": "INSERT INTO..."},
 *     {"seq": 2, "sql": "UPDATE..."}
 *   ]
 * }
 * 
 * @author GDC Implementation
 * @version 1.0
 */
public class SyncHandler implements HttpHandler {
    
    @Override
    public void handle(HttpExchange exchange) throws IOException {
        if (!HttpUtils.isMethod(exchange, "POST")) {
            HttpUtils.sendErrorResponse(exchange, 405, "Method not allowed. Use POST.");
            return;
        }
        
        try {
            String requestBody = HttpUtils.readRequestBody(exchange);
            System.out.println("[Sync] Received WAL sync request");
            
            // Parse the sync request (simple JSON parsing)
            String database = extractJsonString(requestBody, "database");
            String table = extractJsonString(requestBody, "table");
            List<WalEntry> entries = parseEntries(requestBody);
            
            if (database == null || table == null) {
                HttpUtils.sendErrorResponse(exchange, 400, "Missing database or table");
                return;
            }
            
            // Get current sequence for this table
            long currentSeq = SlaveSequenceTracker.getSequence(database, table);
            
            int applied = 0;
            int skipped = 0;
            List<String> errors = new ArrayList<>();
            
            for (WalEntry entry : entries) {
                // Skip already applied entries
                if (entry.seq <= currentSeq) {
                    skipped++;
                    continue;
                }
                
                // Prepend database context
                String sqlWithContext = "__DB:" + database + "__ " + entry.sql;
                
                System.out.println("[Sync] Applying seq " + entry.seq + ": " + entry.sql);
                String result = SQLExecutor.executeSQL(sqlWithContext);
                
                if (result.startsWith("ERROR") || result.startsWith("EXCEPTION")) {
                    errors.add("seq " + entry.seq + ": " + result);
                } else {
                    SlaveSequenceTracker.updateSequence(database, table, entry.seq);
                    applied++;
                }
            }
            
            // Build response
            StringBuilder response = new StringBuilder();
            response.append("{\"status\":\"");
            response.append(errors.isEmpty() ? "ok" : "partial");
            response.append("\",\"applied\":").append(applied);
            response.append(",\"skipped\":").append(skipped);
            response.append(",\"final_seq\":").append(SlaveSequenceTracker.getSequence(database, table));
            
            if (!errors.isEmpty()) {
                response.append(",\"errors\":[");
                for (int i = 0; i < errors.size(); i++) {
                    if (i > 0) response.append(",");
                    response.append("\"").append(escapeJson(errors.get(i))).append("\"");
                }
                response.append("]");
            }
            response.append("}");
            
            HttpUtils.sendJsonResponse(exchange, 200, response.toString());
            System.out.println("[Sync] Completed: " + applied + " applied, " + skipped + " skipped");
            
        } catch (Exception e) {
            System.err.println("[Sync] Error: " + e.getMessage());
            e.printStackTrace();
            HttpUtils.sendErrorResponse(exchange, 500, "Sync error: " + e.getMessage());
        }
    }
    
    /**
     * Simple JSON string extraction.
     */
    private String extractJsonString(String json, String key) {
        String pattern = "\"" + key + "\":\"";
        int start = json.indexOf(pattern);
        if (start < 0) return null;
        
        start += pattern.length();
        int end = json.indexOf("\"", start);
        if (end < 0) return null;
        
        return json.substring(start, end);
    }
    
    /**
     * Parses WAL entries from JSON.
     */
    private List<WalEntry> parseEntries(String json) {
        List<WalEntry> entries = new ArrayList<>();
        
        int entriesStart = json.indexOf("\"entries\":[");
        if (entriesStart < 0) return entries;
        
        entriesStart = json.indexOf("[", entriesStart);
        int entriesEnd = json.lastIndexOf("]");
        if (entriesStart < 0 || entriesEnd < 0) return entries;
        
        String entriesJson = json.substring(entriesStart + 1, entriesEnd);
        
        // Parse each entry object
        int pos = 0;
        while (pos < entriesJson.length()) {
            int objStart = entriesJson.indexOf("{", pos);
            if (objStart < 0) break;
            
            int objEnd = entriesJson.indexOf("}", objStart);
            if (objEnd < 0) break;
            
            String entryJson = entriesJson.substring(objStart, objEnd + 1);
            
            // Extract seq
            long seq = extractJsonLong(entryJson, "seq");
            String sql = extractJsonString(entryJson, "sql");
            
            if (seq > 0 && sql != null) {
                // Unescape the SQL
                sql = sql.replace("\\\"", "\"").replace("\\\\", "\\");
                entries.add(new WalEntry(seq, sql));
            }
            
            pos = objEnd + 1;
        }
        
        return entries;
    }
    
    private long extractJsonLong(String json, String key) {
        String pattern = "\"" + key + "\":";
        int start = json.indexOf(pattern);
        if (start < 0) return -1;
        
        start += pattern.length();
        int end = start;
        while (end < json.length() && (Character.isDigit(json.charAt(end)) || json.charAt(end) == '-')) {
            end++;
        }
        
        try {
            return Long.parseLong(json.substring(start, end));
        } catch (NumberFormatException e) {
            return -1;
        }
    }
    
    private String escapeJson(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
    
    private static class WalEntry {
        final long seq;
        final String sql;
        
        WalEntry(long seq, String sql) {
            this.seq = seq;
            this.sql = sql;
        }
    }
}

