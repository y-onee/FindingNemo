package main.shared.transaction;

import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for LockManager.
 * Tests read/write lock acquisition, conflict detection, and lock release.
 */
@DisplayName("LockManager Tests")
class LockManagerTest {

    @BeforeEach
    void setUp() {
        // Release all locks before each test to ensure isolation
        LockManager.releaseAllLocks("user1");
        LockManager.releaseAllLocks("user2");
        LockManager.releaseAllLocks("user3");
    }

    @AfterEach
    void tearDown() {
        // Clean up after tests
        LockManager.releaseAllLocks("user1");
        LockManager.releaseAllLocks("user2");
        LockManager.releaseAllLocks("user3");
    }

    @Nested
    @DisplayName("Write Lock Tests")
    class WriteLockTests {

        @Test
        @DisplayName("Should acquire write lock on unlocked table")
        void shouldAcquireWriteLockOnUnlockedTable() {
            boolean acquired = LockManager.acquireWriteLock("users", "user1");
            
            assertTrue(acquired);
        }

        @Test
        @DisplayName("Should allow same user to acquire write lock again")
        void shouldAllowSameUserToAcquireWriteLockAgain() {
            LockManager.acquireWriteLock("users", "user1");
            
            boolean acquiredAgain = LockManager.acquireWriteLock("users", "user1");
            
            assertTrue(acquiredAgain);
        }

        @Test
        @DisplayName("Should deny write lock when another user holds it")
        void shouldDenyWriteLockWhenAnotherUserHoldsIt() {
            LockManager.acquireWriteLock("users", "user1");
            
            boolean acquired = LockManager.acquireWriteLock("users", "user2");
            
            assertFalse(acquired);
        }

        @Test
        @DisplayName("Should deny write lock when other users have read locks")
        void shouldDenyWriteLockWhenOtherUsersHaveReadLocks() {
            LockManager.acquireReadLock("users", "user1");
            
            boolean acquired = LockManager.acquireWriteLock("users", "user2");
            
            assertFalse(acquired);
        }

        @Test
        @DisplayName("Should allow write lock when user already has read lock")
        void shouldAllowWriteLockWhenUserAlreadyHasReadLock() {
            LockManager.acquireReadLock("users", "user1");
            
            boolean acquired = LockManager.acquireWriteLock("users", "user1");
            
            assertTrue(acquired);
        }

        @Test
        @DisplayName("Should release write lock properly")
        void shouldReleaseWriteLockProperly() {
            LockManager.acquireWriteLock("users", "user1");
            
            LockManager.releaseWriteLock("users", "user1");
            
            // Another user should now be able to acquire it
            boolean acquired = LockManager.acquireWriteLock("users", "user2");
            assertTrue(acquired);
        }

        @Test
        @DisplayName("Should not release write lock held by different user")
        void shouldNotReleaseWriteLockHeldByDifferentUser() {
            LockManager.acquireWriteLock("users", "user1");
            
            LockManager.releaseWriteLock("users", "user2");
            
            // user2 should still not be able to acquire
            boolean acquired = LockManager.acquireWriteLock("users", "user2");
            assertFalse(acquired);
        }
    }

    @Nested
    @DisplayName("Read Lock Tests")
    class ReadLockTests {

        @Test
        @DisplayName("Should acquire read lock on unlocked table")
        void shouldAcquireReadLockOnUnlockedTable() {
            boolean acquired = LockManager.acquireReadLock("users", "user1");
            
            assertTrue(acquired);
        }

        @Test
        @DisplayName("Should allow multiple users to have read locks")
        void shouldAllowMultipleUsersToHaveReadLocks() {
            boolean acquired1 = LockManager.acquireReadLock("users", "user1");
            boolean acquired2 = LockManager.acquireReadLock("users", "user2");
            boolean acquired3 = LockManager.acquireReadLock("users", "user3");
            
            assertTrue(acquired1);
            assertTrue(acquired2);
            assertTrue(acquired3);
        }

        @Test
        @DisplayName("Should deny read lock when another user has write lock")
        void shouldDenyReadLockWhenAnotherUserHasWriteLock() {
            LockManager.acquireWriteLock("users", "user1");
            
            boolean acquired = LockManager.acquireReadLock("users", "user2");
            
            assertFalse(acquired);
        }

        @Test
        @DisplayName("Should allow read lock when same user has write lock")
        void shouldAllowReadLockWhenSameUserHasWriteLock() {
            LockManager.acquireWriteLock("users", "user1");
            
            boolean acquired = LockManager.acquireReadLock("users", "user1");
            
            assertTrue(acquired);
        }

        @Test
        @DisplayName("Should release read lock properly")
        void shouldReleaseReadLockProperly() {
            LockManager.acquireReadLock("users", "user1");
            
            LockManager.releaseReadLock("users", "user1");
            
            // Write lock should now be possible by another user
            boolean acquired = LockManager.acquireWriteLock("users", "user2");
            assertTrue(acquired);
        }
    }

    @Nested
    @DisplayName("Release All Locks Tests")
    class ReleaseAllLocksTests {

        @Test
        @DisplayName("Should release all write locks for user")
        void shouldReleaseAllWriteLocksForUser() {
            LockManager.acquireWriteLock("users", "user1");
            LockManager.acquireWriteLock("products", "user1");
            LockManager.acquireWriteLock("orders", "user1");
            
            LockManager.releaseAllLocks("user1");
            
            // All tables should now be acquirable by user2
            assertTrue(LockManager.acquireWriteLock("users", "user2"));
            assertTrue(LockManager.acquireWriteLock("products", "user2"));
            assertTrue(LockManager.acquireWriteLock("orders", "user2"));
        }

        @Test
        @DisplayName("Should release all read locks for user")
        void shouldReleaseAllReadLocksForUser() {
            LockManager.acquireReadLock("users", "user1");
            LockManager.acquireReadLock("products", "user1");
            
            LockManager.releaseAllLocks("user1");
            
            // Write locks should now be acquirable
            assertTrue(LockManager.acquireWriteLock("users", "user2"));
            assertTrue(LockManager.acquireWriteLock("products", "user2"));
        }

        @Test
        @DisplayName("Should handle release all locks for user with no locks")
        void shouldHandleReleaseAllLocksForUserWithNoLocks() {
            assertDoesNotThrow(() -> LockManager.releaseAllLocks("userWithNoLocks"));
        }
    }

    @Nested
    @DisplayName("Lock Conflict Scenarios")
    class LockConflictScenarios {

        @Test
        @DisplayName("Write-Write conflict between users")
        void writeWriteConflictBetweenUsers() {
            assertTrue(LockManager.acquireWriteLock("users", "user1"));
            assertFalse(LockManager.acquireWriteLock("users", "user2"));
        }

        @Test
        @DisplayName("Write-Read conflict")
        void writeReadConflict() {
            assertTrue(LockManager.acquireWriteLock("users", "user1"));
            assertFalse(LockManager.acquireReadLock("users", "user2"));
        }

        @Test
        @DisplayName("Read-Write conflict")
        void readWriteConflict() {
            assertTrue(LockManager.acquireReadLock("users", "user1"));
            assertFalse(LockManager.acquireWriteLock("users", "user2"));
        }

        @Test
        @DisplayName("Read-Read is allowed")
        void readReadIsAllowed() {
            assertTrue(LockManager.acquireReadLock("users", "user1"));
            assertTrue(LockManager.acquireReadLock("users", "user2"));
        }

        @Test
        @DisplayName("Lock on different tables should not conflict")
        void lockOnDifferentTablesShouldNotConflict() {
            assertTrue(LockManager.acquireWriteLock("users", "user1"));
            assertTrue(LockManager.acquireWriteLock("products", "user2"));
        }
    }

    @Nested
    @DisplayName("Lock Release Order Tests")
    class LockReleaseOrderTests {

        @Test
        @DisplayName("Should allow write lock after all readers release")
        void shouldAllowWriteLockAfterAllReadersRelease() {
            LockManager.acquireReadLock("users", "user1");
            LockManager.acquireReadLock("users", "user2");
            
            // Write should fail
            assertFalse(LockManager.acquireWriteLock("users", "user3"));
            
            // Release both readers
            LockManager.releaseReadLock("users", "user1");
            LockManager.releaseReadLock("users", "user2");
            
            // Now write should succeed
            assertTrue(LockManager.acquireWriteLock("users", "user3"));
        }

        @Test
        @DisplayName("Should allow read lock after write lock release")
        void shouldAllowReadLockAfterWriteLockRelease() {
            LockManager.acquireWriteLock("users", "user1");
            
            // Read should fail
            assertFalse(LockManager.acquireReadLock("users", "user2"));
            
            // Release write lock
            LockManager.releaseWriteLock("users", "user1");
            
            // Now read should succeed
            assertTrue(LockManager.acquireReadLock("users", "user2"));
        }
    }

    @Nested
    @DisplayName("Lock Status Display Tests")
    class LockStatusDisplayTests {

        @Test
        @DisplayName("Should display lock status without throwing")
        void shouldDisplayLockStatusWithoutThrowing() {
            LockManager.acquireWriteLock("users", "user1");
            LockManager.acquireReadLock("products", "user2");
            
            assertDoesNotThrow(() -> LockManager.showLockStatus());
        }

        @Test
        @DisplayName("Should handle show lock status when empty")
        void shouldHandleShowLockStatusWhenEmpty() {
            assertDoesNotThrow(() -> LockManager.showLockStatus());
        }
    }
}

