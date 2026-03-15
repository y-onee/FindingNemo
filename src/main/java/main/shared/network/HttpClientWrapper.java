package main.shared.network;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * HTTP client wrapper for making REST API calls to storage nodes.
 * Handles connection management, request/response serialization.
 * 
 * @author Storage Node Implementation
 * @version 2.0
 */
public class HttpClientWrapper {
    
    private final String baseUrl;
    private static final int DEFAULT_CONNECT_TIMEOUT = 5000;
    private static final int DEFAULT_READ_TIMEOUT = 30000;
    
    /**
     * Creates a new HttpClientWrapper with the specified base URL.
     */
    public HttpClientWrapper(String baseUrl) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }
    
    /**
     * Executes a SQL command on the storage node.
     */
    public String executeSQL(String sql) throws IOException {
        JsonUtils.ExecuteRequest request = new JsonUtils.ExecuteRequest(sql);
        String requestJson = JsonUtils.toJson(request);
        
        JsonUtils.ExecuteResponse response = post("/execute", requestJson);
        
        if (response.hasError()) {
            return "ERROR: " + response.getError();
        }
        
        return response.getResult() != null ? response.getResult() : "";
    }
    
    /**
     * Checks the health of the storage node.
     */
    public boolean checkHealth() {
        try {
            int statusCode = get("/health");
            return statusCode == 200;
        } catch (IOException e) {
            return false;
        }
    }
    
    /**
     * Health check with sequence numbers. Returns slave's sequences.
     * @return Map of "db.table" -> sequence number, or null if unhealthy
     */
    public java.util.Map<String, Long> checkHealthWithSequences() {
        try {
            String response = postRaw("/health", "{}");
            return parseSequencesFromResponse(response);
        } catch (IOException e) {
            return null;
        }
    }
    
    /**
     * Sends WAL entries to slave for sync/recovery.
     * @return Response JSON or error message
     */
    public String syncWalEntries(String database, String table, java.util.List<WalSyncEntry> entries) throws IOException {
        StringBuilder json = new StringBuilder();
        json.append("{\"database\":\"").append(database).append("\",");
        json.append("\"table\":\"").append(table).append("\",");
        json.append("\"entries\":[");
        
        for (int i = 0; i < entries.size(); i++) {
            if (i > 0) json.append(",");
            WalSyncEntry e = entries.get(i);
            json.append("{\"seq\":").append(e.seq);
            json.append(",\"sql\":\"").append(escapeJson(e.sql)).append("\"}");
        }
        json.append("]}");
        
        return postRaw("/sync", json.toString());
    }
    
    /**
     * WAL entry for sync.
     */
    public static class WalSyncEntry {
        public final long seq;
        public final String sql;
        
        public WalSyncEntry(long seq, String sql) {
            this.seq = seq;
            this.sql = sql;
        }
    }
    
    private String escapeJson(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    }
    
    private java.util.Map<String, Long> parseSequencesFromResponse(String response) {
        java.util.Map<String, Long> sequences = new java.util.HashMap<>();
        
        // Find sequences object
        int seqStart = response.indexOf("\"sequences\":{");
        if (seqStart < 0) return sequences;
        
        seqStart = response.indexOf("{", seqStart);
        int seqEnd = response.indexOf("}", seqStart);
        if (seqStart < 0 || seqEnd < 0) return sequences;
        
        String seqJson = response.substring(seqStart + 1, seqEnd);
        if (seqJson.trim().isEmpty()) return sequences;
        
        // Parse key:value pairs
        String[] pairs = seqJson.split(",");
        for (String pair : pairs) {
            String[] kv = pair.split(":");
            if (kv.length == 2) {
                String key = kv[0].trim().replace("\"", "");
                try {
                    long value = Long.parseLong(kv[1].trim());
                    sequences.put(key, value);
                } catch (NumberFormatException e) {
                    // Skip
                }
            }
        }
        
        return sequences;
    }
    
    /**
     * Sends a POST request and returns raw response body.
     */
    private String postRaw(String endpoint, String jsonBody) throws IOException {
        java.net.URL url = new java.net.URL(baseUrl + endpoint);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        
        try {
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setDoOutput(true);
            conn.setConnectTimeout(DEFAULT_CONNECT_TIMEOUT);
            conn.setReadTimeout(DEFAULT_READ_TIMEOUT);
            
            try (OutputStream os = conn.getOutputStream()) {
                byte[] input = jsonBody.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                os.write(input, 0, input.length);
            }
            
            int responseCode = conn.getResponseCode();
            return readResponse(conn, responseCode);
            
        } finally {
            conn.disconnect();
        }
    }
    
    /**
     * Sends a POST request to the specified endpoint.
     */
    private JsonUtils.ExecuteResponse post(String endpoint, String jsonBody) throws IOException {
        URL url = new URL(baseUrl + endpoint);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        
        try {
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setDoOutput(true);
            conn.setConnectTimeout(DEFAULT_CONNECT_TIMEOUT);
            conn.setReadTimeout(DEFAULT_READ_TIMEOUT);
            
            try (OutputStream os = conn.getOutputStream()) {
                byte[] input = jsonBody.getBytes(StandardCharsets.UTF_8);
                os.write(input, 0, input.length);
            }
            
            int responseCode = conn.getResponseCode();
            String responseBody = readResponse(conn, responseCode);
            
            JsonUtils.ExecuteResponse response = JsonUtils.parseResponse(responseBody);
            if (response == null) {
                response = new JsonUtils.ExecuteResponse();
                if (responseCode >= 200 && responseCode < 300) {
                    response.setResult(responseBody);
                } else {
                    response.setError("HTTP " + responseCode + ": " + responseBody);
                }
            }
            
            return response;
            
        } finally {
            conn.disconnect();
        }
    }
    
    /**
     * Sends a GET request to the specified endpoint.
     */
    private int get(String endpoint) throws IOException {
        URL url = new URL(baseUrl + endpoint);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        
        try {
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(DEFAULT_CONNECT_TIMEOUT);
            conn.setReadTimeout(DEFAULT_READ_TIMEOUT);
            
            return conn.getResponseCode();
            
        } finally {
            conn.disconnect();
        }
    }
    
    /**
     * Reads the response body from an HttpURLConnection.
     */
    private String readResponse(HttpURLConnection conn, int responseCode) throws IOException {
        InputStream inputStream = (responseCode >= 200 && responseCode < 300) 
            ? conn.getInputStream() 
            : conn.getErrorStream();
        
        if (inputStream == null) {
            return "";
        }
        
        StringBuilder response = new StringBuilder();
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (response.length() > 0) {
                    response.append("\n");
                }
                response.append(line);
            }
        }
        
        return response.toString();
    }
}

