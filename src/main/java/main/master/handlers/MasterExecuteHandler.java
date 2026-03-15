package main.master.handlers;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import main.master.Master;
import main.shared.network.HttpUtils;
import main.shared.transaction.UserSessionManager;

import java.io.IOException;

/**
 * HTTP handler for Master SQL execution requests.
 * Allows Python and other clients to send SQL commands via HTTP.
 * 
 * @author GDC Implementation
 * @version 1.0
 */
public class MasterExecuteHandler implements HttpHandler {
    
    private final Master master;
    private static final Gson gson = new Gson();
    
    public MasterExecuteHandler(Master master) {
        this.master = master;
    }
    
    @Override
    public void handle(HttpExchange exchange) throws IOException {
        if (!HttpUtils.isMethod(exchange, "POST")) {
            HttpUtils.sendErrorResponse(exchange, 405, "Method not allowed. Use POST.");
            return;
        }
        
        try {
            String requestBody = HttpUtils.readRequestBody(exchange);
            
            JsonObject jsonObject = gson.fromJson(requestBody, JsonObject.class);
            
            if (jsonObject == null || !jsonObject.has("sql")) {
                HttpUtils.sendErrorResponse(exchange, 400, "SQL command is required in 'sql' field");
                return;
            }
            
            String sql = jsonObject.get("sql").getAsString();
            if (sql == null || sql.trim().isEmpty()) {
                HttpUtils.sendErrorResponse(exchange, 400, "SQL command cannot be empty");
                return;
            }
            
            String username = "api_user";
            if (jsonObject.has("username")) {
                username = jsonObject.get("username").getAsString();
                if (username == null || username.trim().isEmpty()) {
                    username = "api_user";
                }
            }
            
            UserSessionManager.setCurrentActiveUser(username);
            
            String result = master.executeSQL(sql, username);
            
            HttpUtils.sendSuccessResponse(exchange, result);
            
        } catch (Exception e) {
            System.err.println("Error processing Master request: " + e.getMessage());
            e.printStackTrace();
            HttpUtils.sendErrorResponse(exchange, 500, "Internal server error: " + e.getMessage());
        }
    }
}

