package main.shared.transaction;

import org.junit.jupiter.api.*;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for UserSessionManager.
 * Tests user session management and active transaction tracking.
 */
@DisplayName("UserSessionManager Tests")
class UserSessionManagerTest {

    @BeforeEach
    void setUp() {
        // Clear state before each test
        UserSessionManager.setCurrentActiveUser(null);
        // End any active transactions
        for (String user : UserSessionManager.getActiveUsers()) {
            UserSessionManager.endUserTransaction(user);
        }
    }

    @AfterEach
    void tearDown() {
        // Clean up after tests
        UserSessionManager.setCurrentActiveUser(null);
        for (String user : UserSessionManager.getActiveUsers()) {
            UserSessionManager.endUserTransaction(user);
        }
    }

    @Nested
    @DisplayName("Start Transaction Tests")
    class StartTransactionTests {

        @Test
        @DisplayName("Should start transaction for user")
        void shouldStartTransactionForUser() {
            UserSessionManager.startUserTransaction("user1");
            
            Set<String> activeUsers = UserSessionManager.getActiveUsers();
            assertTrue(activeUsers.contains("user1"));
        }

        @Test
        @DisplayName("Should set user as current active user")
        void shouldSetUserAsCurrentActiveUser() {
            UserSessionManager.startUserTransaction("user1");
            
            assertEquals("user1", UserSessionManager.getCurrentActiveUser());
        }

        @Test
        @DisplayName("Should allow multiple users with active transactions")
        void shouldAllowMultipleUsersWithActiveTransactions() {
            UserSessionManager.startUserTransaction("user1");
            UserSessionManager.startUserTransaction("user2");
            UserSessionManager.startUserTransaction("user3");
            
            Set<String> activeUsers = UserSessionManager.getActiveUsers();
            assertEquals(3, activeUsers.size());
            assertTrue(activeUsers.contains("user1"));
            assertTrue(activeUsers.contains("user2"));
            assertTrue(activeUsers.contains("user3"));
        }
    }

    @Nested
    @DisplayName("End Transaction Tests")
    class EndTransactionTests {

        @Test
        @DisplayName("Should end transaction for user")
        void shouldEndTransactionForUser() {
            UserSessionManager.startUserTransaction("user1");
            
            UserSessionManager.endUserTransaction("user1");
            
            Set<String> activeUsers = UserSessionManager.getActiveUsers();
            assertFalse(activeUsers.contains("user1"));
        }

        @Test
        @DisplayName("Should clear current user if ended transaction")
        void shouldClearCurrentUserIfEndedTransaction() {
            UserSessionManager.startUserTransaction("user1");
            assertEquals("user1", UserSessionManager.getCurrentActiveUser());
            
            UserSessionManager.endUserTransaction("user1");
            
            assertNull(UserSessionManager.getCurrentActiveUser());
        }

        @Test
        @DisplayName("Should not clear current user if different user ends transaction")
        void shouldNotClearCurrentUserIfDifferentUserEndsTransaction() {
            UserSessionManager.startUserTransaction("user1");
            UserSessionManager.startUserTransaction("user2"); // This sets user2 as current
            
            UserSessionManager.endUserTransaction("user1");
            
            assertEquals("user2", UserSessionManager.getCurrentActiveUser());
        }
    }

    @Nested
    @DisplayName("Current Active User Tests")
    class CurrentActiveUserTests {

        @Test
        @DisplayName("Should return null when no active user")
        void shouldReturnNullWhenNoActiveUser() {
            assertNull(UserSessionManager.getCurrentActiveUser());
        }

        @Test
        @DisplayName("Should set and get current active user")
        void shouldSetAndGetCurrentActiveUser() {
            UserSessionManager.setCurrentActiveUser("user1");
            
            assertEquals("user1", UserSessionManager.getCurrentActiveUser());
        }

        @Test
        @DisplayName("Should override current active user")
        void shouldOverrideCurrentActiveUser() {
            UserSessionManager.setCurrentActiveUser("user1");
            UserSessionManager.setCurrentActiveUser("user2");
            
            assertEquals("user2", UserSessionManager.getCurrentActiveUser());
        }
    }

    @Nested
    @DisplayName("Get Active Users Tests")
    class GetActiveUsersTests {

        @Test
        @DisplayName("Should return empty set when no active users")
        void shouldReturnEmptySetWhenNoActiveUsers() {
            Set<String> activeUsers = UserSessionManager.getActiveUsers();
            
            assertTrue(activeUsers.isEmpty());
        }

        @Test
        @DisplayName("Should return only users with active transactions")
        void shouldReturnOnlyUsersWithActiveTransactions() {
            UserSessionManager.startUserTransaction("user1");
            UserSessionManager.startUserTransaction("user2");
            UserSessionManager.endUserTransaction("user1");
            
            Set<String> activeUsers = UserSessionManager.getActiveUsers();
            
            assertEquals(1, activeUsers.size());
            assertTrue(activeUsers.contains("user2"));
        }
    }

    @Nested
    @DisplayName("Show Active Users Tests")
    class ShowActiveUsersTests {

        @Test
        @DisplayName("Should not throw when displaying active users")
        void shouldNotThrowWhenDisplayingActiveUsers() {
            UserSessionManager.startUserTransaction("user1");
            
            assertDoesNotThrow(() -> UserSessionManager.showActiveUsers());
        }

        @Test
        @DisplayName("Should handle showing active users when empty")
        void shouldHandleShowingActiveUsersWhenEmpty() {
            assertDoesNotThrow(() -> UserSessionManager.showActiveUsers());
        }
    }

    @Nested
    @DisplayName("Transaction State Transitions")
    class TransactionStateTransitions {

        @Test
        @DisplayName("Should track start-end-start cycle correctly")
        void shouldTrackStartEndStartCycleCorrectly() {
            UserSessionManager.startUserTransaction("user1");
            assertTrue(UserSessionManager.getActiveUsers().contains("user1"));
            
            UserSessionManager.endUserTransaction("user1");
            assertFalse(UserSessionManager.getActiveUsers().contains("user1"));
            
            UserSessionManager.startUserTransaction("user1");
            assertTrue(UserSessionManager.getActiveUsers().contains("user1"));
        }

        @Test
        @DisplayName("Should handle ending non-existent transaction gracefully")
        void shouldHandleEndingNonExistentTransactionGracefully() {
            assertDoesNotThrow(() -> UserSessionManager.endUserTransaction("nonexistent"));
        }
    }
}

