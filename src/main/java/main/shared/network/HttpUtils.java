package main.shared.network;

import com.sun.net.httpserver.HttpExchange;

import java.io.*;
import java.nio.charset.StandardCharsets;

/**
 * HTTP utility class for server-side HTTP operations.
 * Provides helper methods for reading requests and sending responses.
 * 
 * @author Storage Node Implementation
 * @version 2.0
 */
public class HttpUtils {
    
    /**
     * Reads the request body from an HttpExchange as a string.
     */
    public static String readRequestBody(HttpExchange exchange) throws IOException {
        InputStream is = exchange.getRequestBody();
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (sb.length() > 0) {
                    sb.append("\n");
                }
                sb.append(line);
            }
        }
        return sb.toString();
    }
    
    /**
     * Sends a JSON response with the specified status code.
     */
    public static void sendJsonResponse(HttpExchange exchange, int statusCode, String jsonResponse) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        byte[] responseBytes = jsonResponse.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(statusCode, responseBytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(responseBytes);
        }
    }
    
    /**
     * Sends an error response with the specified status code and error message.
     */
    public static void sendErrorResponse(HttpExchange exchange, int statusCode, String errorMessage) throws IOException {
        String errorJson = JsonUtils.createErrorResponse(errorMessage);
        sendJsonResponse(exchange, statusCode, errorJson);
    }
    
    /**
     * Sends a success response with a result message.
     */
    public static void sendSuccessResponse(HttpExchange exchange, String result) throws IOException {
        String successJson = JsonUtils.createSuccessResponse(result);
        sendJsonResponse(exchange, 200, successJson);
    }
    
    /**
     * Checks if the request method matches the expected method.
     */
    public static boolean isMethod(HttpExchange exchange, String expectedMethod) {
        return expectedMethod.equalsIgnoreCase(exchange.getRequestMethod());
    }
}

