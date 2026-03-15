package main.shared.network;

import com.google.gson.Gson;

/**
 * JSON utility class for handling request/response serialization.
 * Uses Google's Gson library for JSON operations.
 * 
 * @author Storage Node Implementation
 * @version 2.0
 */
public class JsonUtils {
    
    private static final Gson gson = new Gson();
    
    /**
     * Request DTO for SQL execution requests.
     */
    public static class ExecuteRequest {
        private String sql;
        
        public ExecuteRequest() {}
        
        public ExecuteRequest(String sql) {
            this.sql = sql;
        }
        
        public String getSql() {
            return sql;
        }
        
        public void setSql(String sql) {
            this.sql = sql;
        }
    }
    
    /**
     * Response DTO for SQL execution responses.
     */
    public static class ExecuteResponse {
        private String result;
        private String error;
        
        public ExecuteResponse() {}
        
        public ExecuteResponse(String result) {
            this.result = result;
        }
        
        public ExecuteResponse(String error, boolean isError) {
            if (isError) {
                this.error = error;
            } else {
                this.result = error;
            }
        }
        
        public String getResult() {
            return result;
        }
        
        public void setResult(String result) {
            this.result = result;
        }
        
        public String getError() {
            return error;
        }
        
        public void setError(String error) {
            this.error = error;
        }
        
        public boolean hasError() {
            return error != null && !error.isEmpty();
        }
    }
    
    /**
     * Parses a JSON string into an ExecuteRequest object.
     */
    public static ExecuteRequest parseRequest(String json) {
        try {
            return gson.fromJson(json, ExecuteRequest.class);
        } catch (Exception e) {
            return new ExecuteRequest(json.trim().replaceAll("^\"|\"$", ""));
        }
    }
    
    /**
     * Parses a JSON string into an ExecuteResponse object.
     */
    public static ExecuteResponse parseResponse(String json) {
        try {
            return gson.fromJson(json, ExecuteResponse.class);
        } catch (Exception e) {
            return null;
        }
    }
    
    /**
     * Converts an ExecuteRequest to JSON string.
     */
    public static String toJson(ExecuteRequest request) {
        return gson.toJson(request);
    }
    
    /**
     * Converts an ExecuteResponse to JSON string.
     */
    public static String toJson(ExecuteResponse response) {
        return gson.toJson(response);
    }
    
    /**
     * Creates a success response JSON string.
     */
    public static String createSuccessResponse(String result) {
        return toJson(new ExecuteResponse(result));
    }
    
    /**
     * Creates an error response JSON string.
     */
    public static String createErrorResponse(String error) {
        ExecuteResponse response = new ExecuteResponse();
        response.setError(error);
        return toJson(response);
    }
}

