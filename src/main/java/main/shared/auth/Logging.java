package main.shared.auth;

import java.io.*;
import java.time.Instant;
import java.util.Random;

/**
 * Provides logging and auditing functionality for user actions and system events.
 * Handles timestamp generation, IP address simulation, and audit record creation.
 * @author Saayonee Dhepe
 * @version 1.1
 */
public class Logging {
    /**
     * Generates a current timestamp for logging purposes.
     */
    public static Instant timeStamping(){
        return(Instant.now());
    }

    /**
     * Generates a random IP address for simulation purposes.
     */
    public static String ipAddress(){
        Random rand = new Random();

        String ip = rand.nextInt(256) + "."
                + rand.nextInt(256) + "."
                + rand.nextInt(256) + "."
                + rand.nextInt(256);

        return ip;
    }

    /**
     * Fetches the user ID for a given username from the users database.
     */
    public static int fetchUserID(String username) throws IOException {
        File file = new File("users.csv");

        BufferedReader reader = new BufferedReader(new FileReader(file));
        String line = reader.readLine();

        while((line = reader.readLine()) != null) {
            String[] data = line.split(",", 5);
            if(data[1].equals(username)) {
                return Integer.parseInt(data[0]);
            }
        }

        return -1;
    }

    /**
     * Creates an audit record for a user action and writes it to the audit log.
     */
    public static void auditRecord(String username, String action) throws IOException {
        File file = new File("audit.csv");
        BufferedWriter writer = new BufferedWriter(new FileWriter(file, true));
        BufferedReader reader = new BufferedReader(new FileReader(file));
        int id = 1;

        String line;
        id = getId(reader, id);

        if(file.length()==0){
            writer.write("id,timestamp,userId,IP,action");
            writer.newLine();
        }

        writer.write(id+","+timeStamping()+","+fetchUserID(username)+","+ipAddress()+","+action);
        writer.newLine();
        writer.close();
    }

    /**
     * Calculates the next available ID for audit records by reading the last entry.
     */
    static int getId(BufferedReader reader, int id) throws IOException {
        String line;
        String lastLine = null;

        while((line = reader.readLine()) != null) {
            lastLine = line;
        }
        reader.close();

        if (lastLine != null) {
            String[] data = lastLine.split(",", 5);
            id = Integer.parseInt(data[0]) + 1;
        }
        return id;
    }

    /**
     * Displays the last successful login time for a given user.
     */
    public static void displayLastLogin(String username) throws IOException {
        File file = new File("audit.csv");
        if (!file.exists() || file.length() == 0) {
            System.out.println("No previous login records found.");
            return;
        }

        BufferedReader reader = new BufferedReader(new FileReader(file));
        String line;
        String lastLogin = null;
        int userId = fetchUserID(username);

        reader.readLine();

        while ((line = reader.readLine()) != null) {
            String[] data = line.split(",", 5);
            if (Integer.parseInt(data[2]) == userId) {
                lastLogin = data[1];
            }
        }

        reader.close();

        if (lastLogin != null) {
            System.out.println("Last successful login: " + lastLogin);
        } else {
            System.out.println("This is your first login.");
        }
    }
}

