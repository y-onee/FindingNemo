package main.shared.auth;

import java.io.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Random;
import java.util.Scanner;

/**
 * Handles user authentication including registration, login, and password recovery.
 * Implements security features like password hashing and CAPTCHA verification.
 *
 * @author Saayonee Dhepe
 * @version 1.3
 * @see Authenticator
 */
public class Authentication implements Authenticator {

    private Scanner sc = new Scanner(System.in);

    private static final String USER_FILE = "users.csv";

    private static final String HASH_ALGORITHM = "SHA-256";

    private static final int TOKEN_LENGTH = 4;

    /**
     * Registers a new user with the system.
     */
    @Override
    public void registerUser(String username, String password, String securityQuestion, String securityAnswer) {
        File file = new File(USER_FILE);
        String hashedPass = hashing(password);
        String hashedAnswer = hashing(securityAnswer);
        int id = 1;

        try (BufferedWriter writer = new BufferedWriter(new FileWriter(file, true));
             BufferedReader reader = new BufferedReader(new FileReader(file))) {

            String line = reader.readLine();
            id = Logging.getId(reader, id);

            if (file.length() == 0) {
                writer.write("id,username,password,securityQuestion,securityAnswer");
                writer.newLine();
            }

            writer.write(id + "," + username + "," + hashedPass + "," + securityQuestion + "," + hashedAnswer);
            writer.newLine();

            System.out.println("User registered successfully: " + username);

        } catch (IOException e) {
            System.out.println("Error writing user to file: " + e.getMessage());
        }
    }

    /**
     * Hashes a string using SHA-256 algorithm.
     */
    public static String hashing(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance(HASH_ALGORITHM);
            byte[] hashBytes = digest.digest(input.getBytes());

            StringBuilder hexString = new StringBuilder();
            for (byte b : hashBytes) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }

            return hexString.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new SecurityException("Hashing algorithm not available: " + HASH_ALGORITHM, e);
        }
    }

    /**
     * Authenticates a user with username and password.
     */
    @Override
    public boolean userLogin(String username, String password) {
        try (BufferedReader reader = new BufferedReader(new FileReader(USER_FILE))) {
            String line;

            while ((line = reader.readLine()) != null) {
                String[] data = line.split(",", 5);
                if (data.length >= 2 && data[1].equals(username)) {
                    if (data[2].equals(hashing(password))) {
                        if (captcha()) {
                            System.out.println("Logged in successfully as " + data[1]);
                            Logging.displayLastLogin(username);
                            return true;
                        } else {
                            System.out.println("Invalid CAPTCHA! Try again!");
                            return false;
                        }
                    } else {
                        System.out.println("Invalid username or password");
                        return false;
                    }
                }
            }
            System.out.println("User not found");
            return false;

        } catch (IOException e) {
            throw new RuntimeException("Error reading user data during login", e);
        }
    }

    /**
     * Generates and verifies a simple arithmetic CAPTCHA.
     */
    private boolean captcha() {
        Random random = new Random();
        int a = random.nextInt(10) + 1;
        int b = random.nextInt(10) + 1;

        int answer = a + b;

        System.out.print("CAPTCHA: What is " + a + " + " + b + "? ");
        int userInput = sc.nextInt();
        sc.nextLine();

        return userInput == answer;
    }

    /**
     * Handles password recovery process using security questions and token verification.
     */
    @Override
    public void passwordRecovery() throws FileNotFoundException {
        System.out.println("Password Recovery");
        System.out.print("Please enter your username: ");
        String username = sc.nextLine();

        File userFile = new File(USER_FILE);
        if (!userFile.exists()) {
            throw new FileNotFoundException("User data file not found: " + USER_FILE);
        }

        try (BufferedReader reader = new BufferedReader(new FileReader(userFile))) {
            String line;
            boolean userFound = false;

            while ((line = reader.readLine()) != null) {
                String[] data = line.split(",", 5);
                if (data.length >= 5 && data[1].equals(username)) {
                    userFound = true;
                    String securityQuestion = data[3];
                    System.out.println("Security Question: " + securityQuestion);
                    System.out.print("Your answer: ");
                    String userAnswer = sc.nextLine();
                    String securityAnswer = data[4];

                    if (securityAnswer.equals(hashing(userAnswer))) {
                        String generatedToken = generateToken();
                        System.out.println("Your token " + generatedToken + " is valid for 10 minutes.");
                        System.out.print("Please enter your token: ");
                        String userToken = sc.nextLine();

                        if (userToken.equals(generatedToken)) {
                            System.out.print("Please enter your new password: ");
                            String newPass = sc.nextLine();
                            updatePassword(username, newPass);
                        } else {
                            System.out.println("Invalid token! Password recovery failed.");
                        }
                    } else {
                        System.out.println("Invalid security answer! Try again!");
                    }
                    break;
                }
            }

            if (!userFound) {
                System.out.println("Invalid username. This user does not exist.");
            }

        } catch (IOException e) {
            throw new RuntimeException("Error during password recovery process", e);
        }
    }

    /**
     * Generates a secure random token for password recovery.
     */
    public static String generateToken() {
        SecureRandom random = new SecureRandom();
        byte[] array = new byte[TOKEN_LENGTH];
        random.nextBytes(array);

        StringBuilder token = new StringBuilder();
        for (byte b : array) {
            token.append(String.format("%02x", b));
        }
        return token.toString();
    }

    /**
     * Updates a user's password in the storage system.
     */
    private void updatePassword(String username, String newPassword) {
        File inputFile = new File(USER_FILE);
        File tempFile = new File("users_temp.csv");

        try (BufferedReader reader = new BufferedReader(new FileReader(inputFile));
             BufferedWriter writer = new BufferedWriter(new FileWriter(tempFile))) {

            String line = reader.readLine();
            if (line != null) {
                writer.write(line);
                writer.newLine();
            }

            boolean found = false;

            while ((line = reader.readLine()) != null) {
                String[] data = line.split(",", 5);

                if (data.length >= 3 && data[1].equals(username)) {
                    data[2] = hashing(newPassword);
                    found = true;
                }

                writer.write(String.join(",", data));
                writer.newLine();
            }

            if (!found) {
                System.out.println("User not found.");
                return;
            }

        } catch (IOException e) {
            System.out.println("Error updating password: " + e.getMessage());
            return;
        }

        try {
            if (!inputFile.delete()) {
                System.out.println("Could not delete original file.");
                return;
            }
            if (!tempFile.renameTo(inputFile)) {
                System.out.println("Could not rename temp file.");
                return;
            }
            System.out.println("Password updated successfully for user: " + username);

        } catch (SecurityException e) {
            System.out.println("Security error during file operation: " + e.getMessage());
        }
    }
}

