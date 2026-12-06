package com.vericode.vericode_backend.Service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.vericode.vericode_backend.dto.QuestionImportResponseDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class QuestionImportServiceTest {
    private HttpServer server;
    private final AtomicReference<Integer> responseStatus = new AtomicReference<>(200);
    private final AtomicReference<String> responseBody = new AtomicReference<>("");
    private final AtomicReference<String> requestBody = new AtomicReference<>("");
    private QuestionImportService service;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] body = responseBody.get().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(responseStatus.get(), body.length);
            try (var output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        server.start();
        URI endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/graphql");
        service = new QuestionImportService(HttpClient.newHttpClient(), new ObjectMapper(), endpoint);
    }

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void rejectsBlankAndNonHttpsUrlsBeforeMakingRequest() {
        assertThrows(IllegalArgumentException.class, () -> service.preview(" "));
        assertThrows(IllegalArgumentException.class,
                () -> service.preview("http://leetcode.com/problems/two-sum/"));
        assertEquals("", requestBody.get());
    }

    @Test
    void rejectsLookalikeHosts() {
        assertThrows(IllegalArgumentException.class,
                () -> service.preview("https://leetcode.com.evil.example/problems/two-sum/"));
        assertThrows(IllegalArgumentException.class,
                () -> service.preview("https://evil.example/leetcode.com/problems/two-sum/"));
        assertEquals("", requestBody.get());
    }

    @Test
    void rejectsLeetCodeUrlsWithoutProblemSlugBeforeMakingRequest() {
        assertThrows(IllegalArgumentException.class,
                () -> service.preview("https://leetcode.com/contest/weekly-contest/"));
        assertEquals("", requestBody.get());
    }

    @Test
    void importsLeetCodeQuestionUsingExtractedSlug() {
        responseBody.set("""
                {"data":{"question":{
                  "title":"Two Sum",
                  "content":"<p>Find two numbers.</p><strong>Constraints:</strong><ul><li>2 <= nums.length</li></ul>"
                }}}
                """);

        QuestionImportResponseDTO result =
                service.preview("https://leetcode.com/problems/two-sum/");

        assertEquals("LEETCODE", result.getSource());
        assertEquals("Two Sum", result.getTitle());
        assertTrue(result.getDescription().contains("Find two numbers."));
        assertTrue(result.getConstraints().contains("nums.length"));
        assertTrue(requestBody.get().contains("\"titleSlug\":\"two-sum\""));
    }

    @Test
    void reportsNonSuccessfulLeetCodeHttpResponses() {
        responseStatus.set(503);
        responseBody.set("temporarily unavailable");

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> service.preview("https://leetcode.com/problems/two-sum/"));

        assertTrue(error.getMessage().contains("HTTP 503"));
    }

    @Test
    void reportsGraphQlErrorsAndMissingQuestions() {
        responseBody.set("""
                {"errors":[{"message":"Rate limit exceeded"}]}
                """);
        IllegalStateException graphqlError = assertThrows(IllegalStateException.class,
                () -> service.preview("https://leetcode.com/problems/two-sum/"));
        assertTrue(graphqlError.getMessage().contains("Rate limit exceeded"));

        responseBody.set("{\"data\":{\"question\":null}}");
        IllegalStateException missingQuestion = assertThrows(IllegalStateException.class,
                () -> service.preview("https://leetcode.com/problems/unknown-problem/"));
        assertTrue(missingQuestion.getMessage().contains("not found"));
    }
}
