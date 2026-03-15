package main.shared.network;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for JsonUtils.
 * Tests JSON serialization/deserialization of request/response objects.
 */
@DisplayName("JsonUtils Tests")
class JsonUtilsTest {

    @Nested
    @DisplayName("ExecuteRequest Tests")
    class ExecuteRequestTests {

        @Test
        @DisplayName("Should create ExecuteRequest with SQL")
        void shouldCreateExecuteRequestWithSql() {
            JsonUtils.ExecuteRequest request = new JsonUtils.ExecuteRequest("SELECT * FROM users");
            
            assertEquals("SELECT * FROM users", request.getSql());
        }

        @Test
        @DisplayName("Should create empty ExecuteRequest")
        void shouldCreateEmptyExecuteRequest() {
            JsonUtils.ExecuteRequest request = new JsonUtils.ExecuteRequest();
            
            assertNull(request.getSql());
        }

        @Test
        @DisplayName("Should set SQL via setter")
        void shouldSetSqlViaSetter() {
            JsonUtils.ExecuteRequest request = new JsonUtils.ExecuteRequest();
            request.setSql("INSERT INTO users VALUES (1)");
            
            assertEquals("INSERT INTO users VALUES (1)", request.getSql());
        }
    }

    @Nested
    @DisplayName("ExecuteResponse Tests")
    class ExecuteResponseTests {

        @Test
        @DisplayName("Should create ExecuteResponse with result")
        void shouldCreateExecuteResponseWithResult() {
            JsonUtils.ExecuteResponse response = new JsonUtils.ExecuteResponse("Success");
            
            assertEquals("Success", response.getResult());
            assertNull(response.getError());
            assertFalse(response.hasError());
        }

        @Test
        @DisplayName("Should create ExecuteResponse with error")
        void shouldCreateExecuteResponseWithError() {
            JsonUtils.ExecuteResponse response = new JsonUtils.ExecuteResponse("Table not found", true);
            
            assertNull(response.getResult());
            assertEquals("Table not found", response.getError());
            assertTrue(response.hasError());
        }

        @Test
        @DisplayName("Should create empty ExecuteResponse")
        void shouldCreateEmptyExecuteResponse() {
            JsonUtils.ExecuteResponse response = new JsonUtils.ExecuteResponse();
            
            assertNull(response.getResult());
            assertNull(response.getError());
            assertFalse(response.hasError());
        }

        @Test
        @DisplayName("Should set result via setter")
        void shouldSetResultViaSetter() {
            JsonUtils.ExecuteResponse response = new JsonUtils.ExecuteResponse();
            response.setResult("OK");
            
            assertEquals("OK", response.getResult());
        }

        @Test
        @DisplayName("Should set error via setter")
        void shouldSetErrorViaSetter() {
            JsonUtils.ExecuteResponse response = new JsonUtils.ExecuteResponse();
            response.setError("Connection failed");
            
            assertEquals("Connection failed", response.getError());
            assertTrue(response.hasError());
        }

        @Test
        @DisplayName("hasError should return false for empty error")
        void hasErrorShouldReturnFalseForEmptyError() {
            JsonUtils.ExecuteResponse response = new JsonUtils.ExecuteResponse();
            response.setError("");
            
            assertFalse(response.hasError());
        }
    }

    @Nested
    @DisplayName("Request Parsing Tests")
    class RequestParsingTests {

        @Test
        @DisplayName("Should parse valid JSON request")
        void shouldParseValidJsonRequest() {
            String json = "{\"sql\":\"SELECT * FROM users\"}";
            
            JsonUtils.ExecuteRequest request = JsonUtils.parseRequest(json);
            
            assertNotNull(request);
            assertEquals("SELECT * FROM users", request.getSql());
        }

        @Test
        @DisplayName("Should handle plain SQL string")
        void shouldHandlePlainSqlString() {
            String plainSql = "SELECT * FROM users";
            
            JsonUtils.ExecuteRequest request = JsonUtils.parseRequest(plainSql);
            
            assertNotNull(request);
            assertEquals("SELECT * FROM users", request.getSql());
        }

        @Test
        @DisplayName("Should handle quoted string")
        void shouldHandleQuotedString() {
            String quotedSql = "\"SELECT * FROM users\"";
            
            JsonUtils.ExecuteRequest request = JsonUtils.parseRequest(quotedSql);
            
            assertNotNull(request);
            assertEquals("SELECT * FROM users", request.getSql());
        }

        @Test
        @DisplayName("Should handle malformed JSON gracefully")
        void shouldHandleMalformedJsonGracefully() {
            String malformed = "{sql: broken}";
            
            JsonUtils.ExecuteRequest request = JsonUtils.parseRequest(malformed);
            
            assertNotNull(request);
        }
    }

    @Nested
    @DisplayName("Response Parsing Tests")
    class ResponseParsingTests {

        @Test
        @DisplayName("Should parse valid JSON response with result")
        void shouldParseValidJsonResponseWithResult() {
            String json = "{\"result\":\"OK\"}";
            
            JsonUtils.ExecuteResponse response = JsonUtils.parseResponse(json);
            
            assertNotNull(response);
            assertEquals("OK", response.getResult());
        }

        @Test
        @DisplayName("Should parse valid JSON response with error")
        void shouldParseValidJsonResponseWithError() {
            String json = "{\"error\":\"Table not found\"}";
            
            JsonUtils.ExecuteResponse response = JsonUtils.parseResponse(json);
            
            assertNotNull(response);
            assertEquals("Table not found", response.getError());
            assertTrue(response.hasError());
        }

        @Test
        @DisplayName("Should return null for malformed JSON")
        void shouldReturnNullForMalformedJson() {
            String malformed = "not valid json";
            
            JsonUtils.ExecuteResponse response = JsonUtils.parseResponse(malformed);
            
            assertNull(response);
        }
    }

    @Nested
    @DisplayName("Request Serialization Tests")
    class RequestSerializationTests {

        @Test
        @DisplayName("Should serialize ExecuteRequest to JSON")
        void shouldSerializeExecuteRequestToJson() {
            JsonUtils.ExecuteRequest request = new JsonUtils.ExecuteRequest("SELECT * FROM users");
            
            String json = JsonUtils.toJson(request);
            
            assertNotNull(json);
            assertTrue(json.contains("sql"));
            assertTrue(json.contains("SELECT * FROM users"));
        }

        @Test
        @DisplayName("Should serialize request with special characters")
        void shouldSerializeRequestWithSpecialCharacters() {
            JsonUtils.ExecuteRequest request = new JsonUtils.ExecuteRequest(
                "SELECT * FROM users WHERE name='O\\'Brien'"
            );
            
            String json = JsonUtils.toJson(request);
            
            assertNotNull(json);
        }
    }

    @Nested
    @DisplayName("Response Serialization Tests")
    class ResponseSerializationTests {

        @Test
        @DisplayName("Should serialize ExecuteResponse with result")
        void shouldSerializeExecuteResponseWithResult() {
            JsonUtils.ExecuteResponse response = new JsonUtils.ExecuteResponse("Success");
            
            String json = JsonUtils.toJson(response);
            
            assertNotNull(json);
            assertTrue(json.contains("result"));
            assertTrue(json.contains("Success"));
        }

        @Test
        @DisplayName("Should serialize ExecuteResponse with error")
        void shouldSerializeExecuteResponseWithError() {
            JsonUtils.ExecuteResponse response = new JsonUtils.ExecuteResponse();
            response.setError("Failed");
            
            String json = JsonUtils.toJson(response);
            
            assertNotNull(json);
            assertTrue(json.contains("error"));
            assertTrue(json.contains("Failed"));
        }
    }

    @Nested
    @DisplayName("Helper Method Tests")
    class HelperMethodTests {

        @Test
        @DisplayName("Should create success response JSON")
        void shouldCreateSuccessResponseJson() {
            String json = JsonUtils.createSuccessResponse("Query executed successfully");
            
            assertNotNull(json);
            assertTrue(json.contains("result"));
            assertTrue(json.contains("Query executed successfully"));
        }

        @Test
        @DisplayName("Should create error response JSON")
        void shouldCreateErrorResponseJson() {
            String json = JsonUtils.createErrorResponse("Connection refused");
            
            assertNotNull(json);
            assertTrue(json.contains("error"));
            assertTrue(json.contains("Connection refused"));
        }

        @ParameterizedTest
        @ValueSource(strings = {
            "Simple message",
            "Message with 'quotes'",
            "Message with \"double quotes\"",
            "Multi\nline\nmessage"
        })
        @DisplayName("Should handle various string formats in success response")
        void shouldHandleVariousStringFormatsInSuccessResponse(String message) {
            String json = JsonUtils.createSuccessResponse(message);
            
            assertNotNull(json);
            assertTrue(json.contains("result"));
        }

        @ParameterizedTest
        @ValueSource(strings = {
            "Simple error",
            "Error with 'quotes'",
            "Error: connection refused at host:port"
        })
        @DisplayName("Should handle various string formats in error response")
        void shouldHandleVariousStringFormatsInErrorResponse(String error) {
            String json = JsonUtils.createErrorResponse(error);
            
            assertNotNull(json);
            assertTrue(json.contains("error"));
        }
    }

    @Nested
    @DisplayName("Round-Trip Tests")
    class RoundTripTests {

        @Test
        @DisplayName("Should round-trip ExecuteRequest")
        void shouldRoundTripExecuteRequest() {
            JsonUtils.ExecuteRequest original = new JsonUtils.ExecuteRequest(
                "INSERT INTO users VALUES (1, 'John', 'john@email.com')"
            );
            
            String json = JsonUtils.toJson(original);
            JsonUtils.ExecuteRequest parsed = JsonUtils.parseRequest(json);
            
            assertEquals(original.getSql(), parsed.getSql());
        }

        @Test
        @DisplayName("Should round-trip ExecuteResponse with result")
        void shouldRoundTripExecuteResponseWithResult() {
            JsonUtils.ExecuteResponse original = new JsonUtils.ExecuteResponse("3 rows inserted");
            
            String json = JsonUtils.toJson(original);
            JsonUtils.ExecuteResponse parsed = JsonUtils.parseResponse(json);
            
            assertEquals(original.getResult(), parsed.getResult());
        }

        @Test
        @DisplayName("Should round-trip ExecuteResponse with error")
        void shouldRoundTripExecuteResponseWithError() {
            JsonUtils.ExecuteResponse original = new JsonUtils.ExecuteResponse();
            original.setError("Syntax error in SQL");
            
            String json = JsonUtils.toJson(original);
            JsonUtils.ExecuteResponse parsed = JsonUtils.parseResponse(json);
            
            assertEquals(original.getError(), parsed.getError());
        }
    }

    @Nested
    @DisplayName("Edge Case Tests")
    class EdgeCaseTests {

        @Test
        @DisplayName("Should handle null SQL in request")
        void shouldHandleNullSqlInRequest() {
            JsonUtils.ExecuteRequest request = new JsonUtils.ExecuteRequest(null);
            
            String json = JsonUtils.toJson(request);
            
            assertNotNull(json);
        }

        @Test
        @DisplayName("Should handle empty SQL in request")
        void shouldHandleEmptySqlInRequest() {
            JsonUtils.ExecuteRequest request = new JsonUtils.ExecuteRequest("");
            
            String json = JsonUtils.toJson(request);
            
            assertNotNull(json);
        }

        @Test
        @DisplayName("Should handle very long SQL")
        void shouldHandleVeryLongSql() {
            StringBuilder sb = new StringBuilder("SELECT ");
            for (int i = 0; i < 100; i++) {
                sb.append("column").append(i).append(", ");
            }
            sb.append("column100 FROM very_long_table_name");
            
            JsonUtils.ExecuteRequest request = new JsonUtils.ExecuteRequest(sb.toString());
            String json = JsonUtils.toJson(request);
            JsonUtils.ExecuteRequest parsed = JsonUtils.parseRequest(json);
            
            assertEquals(request.getSql(), parsed.getSql());
        }

        @Test
        @DisplayName("Should handle SQL with unicode characters")
        void shouldHandleSqlWithUnicodeCharacters() {
            String sql = "INSERT INTO users VALUES ('日本語', '中文', 'العربية')";
            
            JsonUtils.ExecuteRequest request = new JsonUtils.ExecuteRequest(sql);
            String json = JsonUtils.toJson(request);
            JsonUtils.ExecuteRequest parsed = JsonUtils.parseRequest(json);
            
            assertEquals(sql, parsed.getSql());
        }
    }
}

