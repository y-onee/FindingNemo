package main.shared.network;

import org.junit.jupiter.api.*;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for HttpClientWrapper.
 * Tests HTTP client operations for slave node communication.
 * Note: Some tests require a running server and may be skipped in unit test phase.
 */
@DisplayName("HttpClientWrapper Tests")
class HttpClientWrapperTest {

    @Nested
    @DisplayName("Constructor Tests")
    class ConstructorTests {

        @Test
        @DisplayName("Should construct with valid URL")
        void shouldConstructWithValidUrl() {
            assertDoesNotThrow(() -> new HttpClientWrapper("http://localhost:8080"));
        }

        @Test
        @DisplayName("Should handle URL with trailing slash")
        void shouldHandleUrlWithTrailingSlash() {
            HttpClientWrapper client = new HttpClientWrapper("http://localhost:8080/");
            
            // Should not throw when constructed
            assertNotNull(client);
        }

        @Test
        @DisplayName("Should handle URL without trailing slash")
        void shouldHandleUrlWithoutTrailingSlash() {
            HttpClientWrapper client = new HttpClientWrapper("http://localhost:8080");
            
            assertNotNull(client);
        }
    }

    @Nested
    @DisplayName("WalSyncEntry Tests")
    class WalSyncEntryTests {

        @Test
        @DisplayName("Should create WalSyncEntry with values")
        void shouldCreateWalSyncEntryWithValues() {
            HttpClientWrapper.WalSyncEntry entry = 
                new HttpClientWrapper.WalSyncEntry(1L, "INSERT INTO users VALUES (1)");
            
            assertEquals(1L, entry.seq);
            assertEquals("INSERT INTO users VALUES (1)", entry.sql);
        }

        @Test
        @DisplayName("Should create multiple WalSyncEntries")
        void shouldCreateMultipleWalSyncEntries() {
            List<HttpClientWrapper.WalSyncEntry> entries = List.of(
                new HttpClientWrapper.WalSyncEntry(1L, "SQL1"),
                new HttpClientWrapper.WalSyncEntry(2L, "SQL2"),
                new HttpClientWrapper.WalSyncEntry(3L, "SQL3")
            );
            
            assertEquals(3, entries.size());
            assertEquals(1L, entries.get(0).seq);
            assertEquals(2L, entries.get(1).seq);
            assertEquals(3L, entries.get(2).seq);
        }
    }

    @Nested
    @DisplayName("Health Check Tests - No Server")
    class HealthCheckNoServerTests {

        @Test
        @DisplayName("Should return false when server unreachable")
        void shouldReturnFalseWhenServerUnreachable() {
            HttpClientWrapper client = new HttpClientWrapper("http://localhost:59999");
            
            boolean healthy = client.checkHealth();
            
            assertFalse(healthy);
        }

        @Test
        @DisplayName("Should return null sequences when server unreachable")
        void shouldReturnNullSequencesWhenServerUnreachable() {
            HttpClientWrapper client = new HttpClientWrapper("http://localhost:59999");
            
            Map<String, Long> sequences = client.checkHealthWithSequences();
            
            assertNull(sequences);
        }
    }

    @Nested
    @DisplayName("Execute SQL Tests - No Server")
    class ExecuteSqlNoServerTests {

        @Test
        @DisplayName("Should throw IOException when server unreachable")
        void shouldThrowIOExceptionWhenServerUnreachable() {
            HttpClientWrapper client = new HttpClientWrapper("http://localhost:59999");
            
            assertThrows(IOException.class, () -> client.executeSQL("SELECT * FROM users"));
        }
    }

    @Nested
    @DisplayName("Sync WAL Tests - No Server")
    class SyncWalNoServerTests {

        @Test
        @DisplayName("Should throw IOException when server unreachable")
        void shouldThrowIOExceptionWhenServerUnreachable() {
            HttpClientWrapper client = new HttpClientWrapper("http://localhost:59999");
            
            List<HttpClientWrapper.WalSyncEntry> entries = List.of(
                new HttpClientWrapper.WalSyncEntry(1L, "INSERT INTO users VALUES (1)")
            );
            
            assertThrows(IOException.class, () -> 
                client.syncWalEntries("testdb", "users", entries));
        }
    }

    @Nested
    @DisplayName("JSON Escaping Tests")
    class JsonEscapingTests {

        @Test
        @DisplayName("Should handle SQL with special characters in WalSyncEntry")
        void shouldHandleSqlWithSpecialCharactersInWalSyncEntry() {
            // Test that special characters don't cause issues in entry creation
            String sqlWithSpecialChars = "INSERT INTO users VALUES ('O\\'Brien', \"quoted\")";
            
            HttpClientWrapper.WalSyncEntry entry = 
                new HttpClientWrapper.WalSyncEntry(1L, sqlWithSpecialChars);
            
            assertEquals(sqlWithSpecialChars, entry.sql);
        }

        @Test
        @DisplayName("Should handle SQL with newlines")
        void shouldHandleSqlWithNewlines() {
            String sqlWithNewlines = "INSERT INTO users\nVALUES\n(1, 'test')";
            
            HttpClientWrapper.WalSyncEntry entry = 
                new HttpClientWrapper.WalSyncEntry(1L, sqlWithNewlines);
            
            assertEquals(sqlWithNewlines, entry.sql);
        }
    }

    @Nested
    @DisplayName("Invalid URL Tests")
    class InvalidUrlTests {

        @Test
        @DisplayName("Should handle malformed URL gracefully")
        void shouldHandleMalformedUrlGracefully() {
            // Creating client with invalid URL should not throw
            assertDoesNotThrow(() -> new HttpClientWrapper("invalid-url"));
        }

        @Test
        @DisplayName("Health check should fail for invalid URL")
        void healthCheckShouldFailForInvalidUrl() {
            HttpClientWrapper client = new HttpClientWrapper("not-a-valid-url");
            
            boolean healthy = client.checkHealth();
            
            assertFalse(healthy);
        }
    }

    @Nested
    @DisplayName("Timeout Behavior Tests")
    class TimeoutBehaviorTests {

        @Test
        @DisplayName("Health check should return false for unreachable host")
        void healthCheckShouldReturnFalseForUnreachableHost() {
            // Use localhost with definitely closed port for faster failure
            HttpClientWrapper client = new HttpClientWrapper("http://localhost:59998");
            
            boolean healthy = client.checkHealth();
            
            // Should return false for unreachable server
            assertFalse(healthy);
        }
    }
}

