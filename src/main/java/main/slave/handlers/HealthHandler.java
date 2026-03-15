package main.slave.handlers;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import main.shared.network.HttpUtils;
import main.slave.SlaveSequenceTracker;

import java.io.IOException;
import java.util.Map;

/**
 * HTTP handler for health check requests.
 * GET /health - Simple health check
 * POST /health - Health check with sequence comparison (returns slave's sequences)
 * 
 * @author Storage Node Implementation
 * @version 2.0
 */
public class HealthHandler implements HttpHandler {
    
    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        
        if (method.equals("GET")) {
            handleSimpleHealth(exchange);
        } else if (method.equals("POST")) {
            handleSequenceHealth(exchange);
        } else {
            HttpUtils.sendErrorResponse(exchange, 405, "Method not allowed. Use GET or POST.");
        }
    }
    
    /**
     * Simple health check - just returns OK.
     */
    private void handleSimpleHealth(HttpExchange exchange) throws IOException {
        String remoteAddress = exchange.getRemoteAddress().toString();
        System.out.println("[Health] Server pinged from: " + remoteAddress);
        
        String response = "{\"status\":\"ok\"}";
        HttpUtils.sendJsonResponse(exchange, 200, response);
    }
    
    /**
     * Sequence-aware health check.
     * Receives master's sequences, returns slave's sequences.
     */
    private void handleSequenceHealth(HttpExchange exchange) throws IOException {
        String remoteAddress = exchange.getRemoteAddress().toString();
        System.out.println("[Health+Seq] Sequence check from: " + remoteAddress);
        
        // Get slave's current sequences
        Map<String, Long> slaveSequences = SlaveSequenceTracker.getAllSequences();
        
        // Build JSON response with sequences
        StringBuilder json = new StringBuilder();
        json.append("{\"status\":\"ok\",\"sequences\":{");
        
        boolean first = true;
        for (Map.Entry<String, Long> entry : slaveSequences.entrySet()) {
            if (!first) json.append(",");
            json.append("\"").append(entry.getKey()).append("\":").append(entry.getValue());
            first = false;
        }
        json.append("}}");
        
        HttpUtils.sendJsonResponse(exchange, 200, json.toString());
    }
}
