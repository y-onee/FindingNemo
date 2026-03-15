package main.shared.auth;

import java.io.FileNotFoundException;

/**
 * Interface defining authentication operations for the DBMS system.
 *
 * @author Saayonee Dhepe
 * @version 1.0
 */
public interface Authenticator {

    /**
     * Authenticates a user with the given credentials.
     */
    boolean userLogin(String username, String password);

    /**
     * Registers a new user in the system.
     */
    void registerUser(String username, String password, String securityQuestion, String securityAnswer);

    /**
     * Initiates the password recovery process.
     */
    void passwordRecovery() throws FileNotFoundException;
}

