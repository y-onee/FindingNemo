package main.slave.handlers;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import main.shared.database.SQLExecutor;
import main.shared.network.HttpUtils;
import main.shared.network.JsonUtils;
import main.slave.SlaveSequenceTracker;

import java.io.IOException;

/**
 * HTTP handler for SQL execution requests.
 * Handles POST requests to /execute endpoint.
 * 
 * @author Storage Node Implementation
 * @version 2.0
 */
public class ExecuteHandler implements HttpHandler {
    
    @Override
    public void handle(HttpExchange exchange) throws IOException {
        // Only accept POST requests
        if (!HttpUtils.isMethod(exchange, "POST")) {
            HttpUtils.sendErrorResponse(exchange, 405, "Method not allowed. Use POST.");
            return;
        }
        
        try {
            // Read request body
            String requestBody = HttpUtils.readRequestBody(exchange);
            
            // Parse SQL command from JSON
            JsonUtils.ExecuteRequest request = JsonUtils.parseRequest(requestBody);
            String sql = request.getSql();
            
            if (sql == null || sql.trim().isEmpty()) {
                HttpUtils.sendErrorResponse(exchange, 400, "SQL command is required");
                return;
            }
            
            // Log incoming command
            System.out.println("--------------------------------");
            System.out.println("---->--server request---->---> " + sql);
            System.out.println("--------------------------------");

            
            // Extract sequence number if present: __SEQ:db.table:N__
            long sequenceNumber = -1;
            String seqKey = null;
            if (sql.startsWith("__SEQ:")) {
                int seqEnd = sql.indexOf("__ ");
                if (seqEnd > 0) {
                    String seqPart = sql.substring(6, seqEnd); // "db.table:N"
                    int colonIdx = seqPart.lastIndexOf(":");
                    if (colonIdx > 0) {
                        seqKey = seqPart.substring(0, colonIdx);
                        try {
                            sequenceNumber = Long.parseLong(seqPart.substring(colonIdx + 1));
                        } catch (NumberFormatException e) {
                            // Ignore
                        }
                    }
                    sql = sql.substring(seqEnd + 3); // Remove __SEQ:...__ prefix
                }
            }
            
            // Execute SQL command
            String result = SQLExecutor.executeSQL(sql);
            
            // Log result summary
            if (result.startsWith("ERROR") || result.startsWith("EXCEPTION")) {
                System.err.println("Command failed: " + sql);
                System.err.println("Error details: " + result.substring(0, Math.min(200, result.length())) + "...");
            } else {
                System.out.println("Command executed successfully: " + sql);
                
                // Update sequence tracker on successful write
                if (sequenceNumber > 0 && seqKey != null) {
                    String[] parts = seqKey.split("\\.", 2);
                    if (parts.length == 2) {
                        SlaveSequenceTracker.updateSequence(parts[0], parts[1], sequenceNumber);
                        System.out.println("Updated sequence: " + seqKey + " -> " + sequenceNumber);
                    }
                }
            }
            System.out.println("--<<--<<-- " + result);
            
            // Send success response
            HttpUtils.sendSuccessResponse(exchange, result);
            
        } catch (Exception e) {
            System.err.println("Error processing request: " + e.getMessage());
            e.printStackTrace();
            HttpUtils.sendErrorResponse(exchange, 500, "Internal server error: " + e.getMessage());
        }
    }
}

