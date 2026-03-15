package main.slave;

import com.sun.net.httpserver.HttpServer;
import main.slave.handlers.ExecuteHandler;
import main.slave.handlers.HealthHandler;
import main.slave.handlers.SyncHandler;

import java.io.IOException;
import java.net.InetSocketAddress;

/**
 * Slave Node Server that accepts SQL commands via REST API.
 * Acts as a slave node that executes commands sent from the Master (GDC).
 * 
 * @author Storage Node Implementation
 * @version 2.0 - REST API (Refactored)
 */
public class SlaveServer {
    
    private static final int DEFAULT_PORT = 8080;
    private final int port;
    private HttpServer server;
    
    /**
     * Creates a new SlaveServer with the default port (8080).
     */
    public SlaveServer() {
        this(DEFAULT_PORT);
    }
    
    /**
     * Creates a new SlaveServer with the specified port.
     */
    public SlaveServer(int port) {
        this.port = port;
    }
    
    /**
     * Starts the HTTP server and begins accepting requests.
     */
    public void start() {
        try {
            server = HttpServer.create(new InetSocketAddress(port), 0);
            
            // Register endpoints
            server.createContext("/execute", new ExecuteHandler());
            server.createContext("/health", new HealthHandler());
            server.createContext("/sync", new SyncHandler());
            
            server.setExecutor(null); // Use default executor
            server.start();
            
            System.out.println();
            System.out.println("----------------------------------------");
            System.out.println("=== SLAVE NODE SERVER ===");
            System.out.println("Slave Node Server (REST API) started on port " + port);
            System.out.println("Endpoints:");
            System.out.println("  POST http://localhost:" + port + "/execute");
            System.out.println("  GET  http://localhost:" + port + "/health");
            System.out.println("  POST http://localhost:" + port + "/sync");
            System.out.println("(Press Ctrl+C to stop)");
            System.out.println("----------------------------------------");
            System.out.println();
            
        } catch (IOException e) {
            System.err.println("Server error: " + e.getMessage());
            e.printStackTrace();
        }
    }
    
    /**
     * Stops the server gracefully.
     */
    public void stop() {
        if (server != null) {
            server.stop(0);
            System.out.println("Stopping Slave Node Server...");
        }
    }
    
    /**
     * Main method to start the Slave Node Server.
     */
    public static void main(String[] args) {
        int port = DEFAULT_PORT;
        
        // Parse port from command line if provided
        if (args.length > 0) {
            try {
                port = Integer.parseInt(args[0]);
            } catch (NumberFormatException e) {
                System.err.println("Invalid port number: " + args[0]);
                System.err.println("Using default port: " + DEFAULT_PORT);
            }
        }
        
        SlaveServer server = new SlaveServer(port);
        
        // Add shutdown hook for graceful shutdown
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.out.println("\nShutting down server...");
            server.stop();
        }));
        
        // Start the server
        server.start();
    }
}

