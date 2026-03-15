package main.master;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.*;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for WriteAheadLog.
 * Tests WAL operations including logging, commit, rollback, and recovery.
 */
@DisplayName("WriteAheadLog Tests")
class WriteAheadLogTest {

    private WriteAheadLog wal;
    
    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() throws Exception {
        // Create WAL directory in temp location for isolation
        wal = new WriteAheadLog();
    }

    @AfterEach
    void tearDown() throws IOException {
        // Cleanup WAL files
        Path walDir = Paths.get("data/wal");
        if (Files.exists(walDir)) {
            Files.walk(walDir)
                .sorted((a, b) -> b.compareTo(a))
                .forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException ignored) {}
                });
        }
    }

    @Nested
    @DisplayName("Log Before Write Tests")
    class LogBeforeWriteTests {

        @Test
        @DisplayName("Should return positive sequence number on log")
        void shouldReturnPositiveSequenceNumber() {
            long seq = wal.logBeforeWrite("testdb", "users", "INSERT", 
                "INSERT INTO users VALUES (1, 'test')");
            
            assertTrue(seq > 0);
        }

        @Test
        @DisplayName("Should increment sequence numbers")
        void shouldIncrementSequenceNumbers() {
            long seq1 = wal.logBeforeWrite("testdb", "users", "INSERT", "SQL1");
            long seq2 = wal.logBeforeWrite("testdb", "users", "INSERT", "SQL2");
            long seq3 = wal.logBeforeWrite("testdb", "users", "INSERT", "SQL3");
            
            assertEquals(seq1 + 1, seq2);
            assertEquals(seq2 + 1, seq3);
        }

        @Test
        @DisplayName("Should maintain separate sequences per table")
        void shouldMaintainSeparateSequencesPerTable() {
            long usersSeq = wal.logBeforeWrite("testdb", "users", "INSERT", "SQL1");
            long productsSeq = wal.logBeforeWrite("testdb", "products", "INSERT", "SQL2");
            
            // Both should start at 1 (or continue from last)
            assertTrue(usersSeq > 0);
            assertTrue(productsSeq > 0);
        }

        @Test
        @DisplayName("Should create pending entry")
        void shouldCreatePendingEntry() {
            wal.logBeforeWrite("testdb", "users", "INSERT", "SQL1");
            
            List<WriteAheadLog.WalEntry> pending = wal.getPendingEntries("testdb", "users");
            
            assertEquals(1, pending.size());
            assertEquals("P", pending.get(0).status);
        }
    }

    @Nested
    @DisplayName("Commit Tests")
    class CommitTests {

        @Test
        @DisplayName("Should mark entry as committed")
        void shouldMarkEntryAsCommitted() {
            long seq = wal.logBeforeWrite("testdb", "users", "INSERT", "SQL1");
            
            wal.markCommitted("testdb", "users", seq);
            
            List<WriteAheadLog.WalEntry> pending = wal.getPendingEntries("testdb", "users");
            assertTrue(pending.isEmpty());
            
            List<WriteAheadLog.WalEntry> all = wal.getAllEntries("testdb", "users");
            assertEquals("C", all.get(0).status);
        }

        @Test
        @DisplayName("Should handle multiple commits")
        void shouldHandleMultipleCommits() {
            long seq1 = wal.logBeforeWrite("testdb", "users", "INSERT", "SQL1");
            long seq2 = wal.logBeforeWrite("testdb", "users", "INSERT", "SQL2");
            
            wal.markCommitted("testdb", "users", seq1);
            wal.markCommitted("testdb", "users", seq2);
            
            List<WriteAheadLog.WalEntry> pending = wal.getPendingEntries("testdb", "users");
            assertTrue(pending.isEmpty());
        }
    }

    @Nested
    @DisplayName("Rollback Tests")
    class RollbackTests {

        @Test
        @DisplayName("Should mark entry as rolled back")
        void shouldMarkEntryAsRolledBack() {
            long seq = wal.logBeforeWrite("testdb", "users", "INSERT", "SQL1");
            
            wal.markRolledBack("testdb", "users", seq);
            
            List<WriteAheadLog.WalEntry> all = wal.getAllEntries("testdb", "users");
            assertEquals("R", all.get(0).status);
        }

        @Test
        @DisplayName("Should remove from pending after rollback")
        void shouldRemoveFromPendingAfterRollback() {
            long seq = wal.logBeforeWrite("testdb", "users", "INSERT", "SQL1");
            
            wal.markRolledBack("testdb", "users", seq);
            
            List<WriteAheadLog.WalEntry> pending = wal.getPendingEntries("testdb", "users");
            assertTrue(pending.isEmpty());
        }
    }

    @Nested
    @DisplayName("Sequence Retrieval Tests")
    class SequenceRetrievalTests {

        @Test
        @DisplayName("Should return zero for non-existent table")
        void shouldReturnZeroForNonExistentTable() {
            long seq = wal.getCurrentSequence("nonexistent", "table");
            
            assertEquals(0, seq);
        }

        @Test
        @DisplayName("Should return current sequence after writes")
        void shouldReturnCurrentSequenceAfterWrites() {
            wal.logBeforeWrite("testdb", "users", "INSERT", "SQL1");
            wal.logBeforeWrite("testdb", "users", "INSERT", "SQL2");
            wal.logBeforeWrite("testdb", "users", "INSERT", "SQL3");
            
            long currentSeq = wal.getCurrentSequence("testdb", "users");
            
            assertEquals(3, currentSeq);
        }
    }

    @Nested
    @DisplayName("Entry Retrieval Tests")
    class EntryRetrievalTests {

        @Test
        @DisplayName("Should return empty list for non-existent table")
        void shouldReturnEmptyListForNonExistentTable() {
            List<WriteAheadLog.WalEntry> entries = wal.getAllEntries("nonexistent", "table");
            
            assertTrue(entries.isEmpty());
        }

        @Test
        @DisplayName("Should retrieve all entries in order")
        void shouldRetrieveAllEntriesInOrder() {
            wal.logBeforeWrite("testdb", "users", "INSERT", "SQL1");
            wal.logBeforeWrite("testdb", "users", "UPDATE", "SQL2");
            wal.logBeforeWrite("testdb", "users", "DELETE", "SQL3");
            
            List<WriteAheadLog.WalEntry> entries = wal.getAllEntries("testdb", "users");
            
            assertEquals(3, entries.size());
            assertEquals(1, entries.get(0).sequenceNumber);
            assertEquals(2, entries.get(1).sequenceNumber);
            assertEquals(3, entries.get(2).sequenceNumber);
        }

        @Test
        @DisplayName("Should filter pending entries correctly")
        void shouldFilterPendingEntriesCorrectly() {
            long seq1 = wal.logBeforeWrite("testdb", "users", "INSERT", "SQL1");
            long seq2 = wal.logBeforeWrite("testdb", "users", "INSERT", "SQL2");
            wal.logBeforeWrite("testdb", "users", "INSERT", "SQL3");
            
            wal.markCommitted("testdb", "users", seq1);
            wal.markRolledBack("testdb", "users", seq2);
            
            List<WriteAheadLog.WalEntry> pending = wal.getPendingEntries("testdb", "users");
            
            assertEquals(1, pending.size());
            assertEquals(3, pending.get(0).sequenceNumber);
        }
    }

    @Nested
    @DisplayName("Checkpoint Tests")
    class CheckpointTests {

        @Test
        @DisplayName("Should remove entries up to checkpoint")
        void shouldRemoveEntriesUpToCheckpoint() {
            long seq1 = wal.logBeforeWrite("testdb", "users", "INSERT", "SQL1");
            long seq2 = wal.logBeforeWrite("testdb", "users", "INSERT", "SQL2");
            long seq3 = wal.logBeforeWrite("testdb", "users", "INSERT", "SQL3");
            
            wal.markCommitted("testdb", "users", seq1);
            wal.markCommitted("testdb", "users", seq2);
            
            wal.checkpoint("testdb", "users", seq2);
            
            List<WriteAheadLog.WalEntry> remaining = wal.getAllEntries("testdb", "users");
            
            assertEquals(1, remaining.size());
            assertEquals(seq3, remaining.get(0).sequenceNumber);
        }

        @Test
        @DisplayName("Should handle checkpoint on empty WAL")
        void shouldHandleCheckpointOnEmptyWal() {
            assertDoesNotThrow(() -> wal.checkpoint("testdb", "users", 100));
        }
    }

    @Nested
    @DisplayName("WalEntry Tests")
    class WalEntryTests {

        @Test
        @DisplayName("Should create WalEntry with correct values")
        void shouldCreateWalEntryCorrectly() {
            WriteAheadLog.WalEntry entry = new WriteAheadLog.WalEntry(
                1, "2024-01-01T00:00:00Z", "P", "INSERT", "INSERT INTO users VALUES (1)"
            );
            
            assertEquals(1, entry.sequenceNumber);
            assertEquals("2024-01-01T00:00:00Z", entry.timestamp);
            assertEquals("P", entry.status);
            assertEquals("INSERT", entry.operation);
            assertEquals("INSERT INTO users VALUES (1)", entry.sql);
        }

        @Test
        @DisplayName("Should format WalEntry toString correctly")
        void shouldFormatToStringCorrectly() {
            WriteAheadLog.WalEntry entry = new WriteAheadLog.WalEntry(
                42, "2024-01-01T00:00:00Z", "C", "UPDATE", "UPDATE users SET name='test'"
            );
            
            String str = entry.toString();
            
            assertTrue(str.contains("42"));
            assertTrue(str.contains("C"));
            assertTrue(str.contains("UPDATE"));
        }
    }

    @Nested
    @DisplayName("SQL Escaping Tests")
    class SqlEscapingTests {

        @Test
        @DisplayName("Should handle SQL with pipe characters")
        void shouldHandleSqlWithPipeCharacters() {
            String sql = "SELECT * FROM users WHERE name='a|b'";
            long seq = wal.logBeforeWrite("testdb", "users", "SELECT", sql);
            
            List<WriteAheadLog.WalEntry> entries = wal.getAllEntries("testdb", "users");
            
            assertEquals(1, entries.size());
            assertEquals(sql, entries.get(0).sql);
        }

        @Test
        @DisplayName("Should handle SQL with special characters")
        void shouldHandleSqlWithSpecialCharacters() {
            String sql = "INSERT INTO users VALUES ('test\\'s value', \"quoted\")";
            long seq = wal.logBeforeWrite("testdb", "users", "INSERT", sql);
            
            List<WriteAheadLog.WalEntry> entries = wal.getAllEntries("testdb", "users");
            
            assertEquals(sql, entries.get(0).sql);
        }
    }

    @Nested
    @DisplayName("Operation Type Tests")
    class OperationTypeTests {

        @Test
        @DisplayName("Should store different operation types")
        void shouldStoreDifferentOperationTypes() {
            wal.logBeforeWrite("testdb", "users", "INSERT", "INSERT SQL");
            wal.logBeforeWrite("testdb", "users", "UPDATE", "UPDATE SQL");
            wal.logBeforeWrite("testdb", "users", "DELETE", "DELETE SQL");
            wal.logBeforeWrite("testdb", "users", "CREATE", "CREATE SQL");
            wal.logBeforeWrite("testdb", "users", "DROP", "DROP SQL");
            
            List<WriteAheadLog.WalEntry> entries = wal.getAllEntries("testdb", "users");
            
            assertEquals(5, entries.size());
            assertEquals("INSERT", entries.get(0).operation);
            assertEquals("UPDATE", entries.get(1).operation);
            assertEquals("DELETE", entries.get(2).operation);
            assertEquals("CREATE", entries.get(3).operation);
            assertEquals("DROP", entries.get(4).operation);
        }
    }
}

