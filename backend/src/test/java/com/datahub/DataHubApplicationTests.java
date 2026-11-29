package com.datahub;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DataHubApplicationTests {

    @TempDir(cleanup = org.junit.jupiter.api.io.CleanupMode.NEVER)
    static Path tempDir;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) throws Exception {
        Files.createDirectories(tempDir.resolve("database"));
        Files.createDirectories(tempDir.resolve("logs"));
        registry.add("datahub.data-dir", tempDir::toString);
    }

    @Autowired
    TestRestTemplate rest;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void flywayInitializedMetadataTables() {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name LIKE 'sys_%'", Integer.class);
        assertTrue(count != null && count >= 20, "系统元数据表应不少于 20 张，实际: " + count);
        Integer history = jdbc.queryForObject("SELECT COUNT(*) FROM flyway_schema_history", Integer.class);
        assertEquals(18, history);
    }

    @Test
    void healthIsOpen() {
        ResponseEntity<String> resp = rest.getForEntity("/api/system/health", String.class);
        assertEquals(200, resp.getStatusCode().value());
        assertTrue(resp.getBody().contains("UP"));
    }

    @Test
    void apiRequiresToken() {
        ResponseEntity<String> noToken = rest.getForEntity("/api/system/health", String.class);
        assertEquals(200, noToken.getStatusCode().value());

        ResponseEntity<String> forbidden = rest.exchange("/api/tables", HttpMethod.GET,
                new HttpEntity<>(new HttpHeaders()), String.class);
        assertEquals(401, forbidden.getStatusCode().value());

        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Auth-Token", "dev-token");
        ResponseEntity<String> withToken = rest.exchange("/api/system/health", HttpMethod.GET,
                new HttpEntity<>(headers), String.class);
        assertEquals(200, withToken.getStatusCode().value());
    }
}