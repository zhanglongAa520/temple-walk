package com.yunshang.xunli.db;

import com.yunshang.xunli.web.Json;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.util.*;

/**
 * Lightweight Java 21 HTTP client for Firebase SQL Connect (PostgreSQL PostgREST).
 * Authenticates via Cloud Run's GCE metadata server OAuth token as service_role.
 */
public final class FirebaseSqlClient {
    private static final URI METADATA_TOKEN_URI = URI.create(
            "http://metadata.google.internal/computeMetadata/v1/instance/service-accounts/default/token");

    private final String baseUrl;
    private final String projectId;
    private final HttpClient http;
    private final String tokenFileOverride;
    private String cachedToken;
    private long tokenExpiresAtMs;

    public FirebaseSqlClient(String projectId, String location, String serviceId) {
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.baseUrl = "https://firebasedataconnect.googleapis.com/v1/projects/"
                + urlEncode(projectId)
                + "/locations/" + urlEncode(location)
                + "/services/" + urlEncode(serviceId)
                + "/postgrest/";
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        this.tokenFileOverride = System.getenv("FIREBASE_SQL_ACCESS_TOKEN_FILE");
    }

    public static FirebaseSqlClient fromEnv() {
        String project = env("FIREBASE_SQL_PROJECT");
        String location = env("FIREBASE_SQL_LOCATION");
        String service = env("FIREBASE_SQL_SERVICE");
        if (project == null || location == null || service == null) return null;
        return new FirebaseSqlClient(project, location, service);
    }

    private static String env(String key) {
        String v = System.getenv(key);
        return (v == null || v.isBlank()) ? null : v.trim();
    }

    public static String urlEncode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    public List<Map<String, Object>> getList(String pathAndQuery) throws SQLException {
        Response res = send("GET", pathAndQuery, null, null);
        if (res.status < 200 || res.status >= 300) {
            throw sqlError("GET", pathAndQuery, res);
        }
        return parseArray(res.body);
    }

    public List<Map<String, Object>> postJson(String pathAndQuery, Object payload, String prefer) throws SQLException {
        Response res = send("POST", pathAndQuery, Json.encode(payload), prefer);
        if (res.status < 200 || res.status >= 300) {
            throw sqlError("POST", pathAndQuery, res);
        }
        if (res.body == null || res.body.isBlank()) return List.of();
        return parseArray(res.body);
    }

    public void delete(String pathAndQuery) throws SQLException {
        Response res = send("DELETE", pathAndQuery, null, null);
        if (res.status < 200 || res.status >= 300) {
            throw sqlError("DELETE", pathAndQuery, res);
        }
    }

    private Response send(String method, String pathAndQuery, String jsonBody, String prefer) throws SQLException {
        String token = accessToken(false);
        Response res = sendOnce(method, pathAndQuery, jsonBody, prefer, token);
        if (res.status == 401) {
            token = accessToken(true);
            res = sendOnce(method, pathAndQuery, jsonBody, prefer, token);
        }
        return res;
    }

    private Response sendOnce(String method, String pathAndQuery, String jsonBody, String prefer, String token) throws SQLException {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + pathAndQuery))
                    .timeout(Duration.ofSeconds(15))
                    .header("Authorization", "Bearer " + token)
                    .header("X-Goog-User-Project", projectId)
                    .header("Accept", "application/json");
            if (prefer != null && !prefer.isBlank()) {
                builder.header("Prefer", prefer);
            }
            if (jsonBody != null) {
                builder.header("Content-Type", "application/json; charset=utf-8");
                builder.method(method, HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8));
            } else {
                builder.method(method, HttpRequest.BodyPublishers.noBody());
            }
            HttpResponse<String> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new Response(response.statusCode(), response.body());
        } catch (IOException e) {
            throw new SQLException("Firebase SQL network error: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SQLException("Firebase SQL request interrupted", e);
        }
    }

    private synchronized String accessToken(boolean forceRefresh) throws SQLException {
        if (tokenFileOverride != null && !tokenFileOverride.isBlank()) {
            try {
                return Files.readString(Path.of(tokenFileOverride), StandardCharsets.UTF_8).trim();
            } catch (IOException e) {
                throw new SQLException("Failed to read access token file", e);
            }
        }
        long now = System.currentTimeMillis();
        if (!forceRefresh && cachedToken != null && now < tokenExpiresAtMs - 60_000L) {
            return cachedToken;
        }
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(METADATA_TOKEN_URI)
                    .timeout(Duration.ofSeconds(5))
                    .header("Metadata-Flavor", "Google")
                    .GET()
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) {
                throw new SQLException("Metadata token request failed with HTTP " + response.statusCode());
            }
            Map<String, Object> map = parseObject(response.body());
            String token = str(map, "access_token");
            long expiresIn = num(map, "expires_in", 300);
            if (token == null || token.isBlank()) {
                throw new SQLException("Metadata token response missing access_token");
            }
            cachedToken = token;
            tokenExpiresAtMs = now + expiresIn * 1000L;
            return token;
        } catch (IOException e) {
            throw new SQLException("Failed to fetch GCE metadata token: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SQLException("Metadata token request interrupted", e);
        }
    }

    private static SQLException sqlError(String method, String path, Response res) {
        String body = res.body == null ? "" : res.body;
        if (body.length() > 300) body = body.substring(0, 300);
        System.err.println("Firebase SQL " + method + " " + path + " failed: HTTP " + res.status + " " + body);
        return new SQLException("Firebase SQL HTTP " + res.status);
    }

    public static String str(Map<String, Object> row, String key) {
        Object v = row.get(key);
        return v == null ? null : v.toString();
    }

    public static long num(Map<String, Object> row, String key, long def) {
        Object v = row.get(key);
        if (v instanceof Number n) return n.longValue();
        if (v instanceof String s) {
            try { return Long.parseLong(s); } catch (NumberFormatException ignored) {}
        }
        return def;
    }

    public static double dbl(Map<String, Object> row, String key, double def) {
        Object v = row.get(key);
        if (v instanceof Number n) return n.doubleValue();
        if (v instanceof String s) {
            try { return Double.parseDouble(s); } catch (NumberFormatException ignored) {}
        }
        return def;
    }

    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> parseArray(String json) throws SQLException {
        Object parsed = new JsonParser(json).parse();
        if (parsed instanceof List<?> list) {
            List<Map<String, Object>> rows = new ArrayList<>(list.size());
            for (Object item : list) {
                if (item instanceof Map<?, ?> m) rows.add((Map<String, Object>) m);
            }
            return rows;
        }
        throw new SQLException("Expected JSON array from Firebase SQL");
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> parseObject(String json) throws SQLException {
        Object parsed = new JsonParser(json).parse();
        if (parsed instanceof Map<?, ?> m) return (Map<String, Object>) m;
        throw new SQLException("Expected JSON object");
    }

    private record Response(int status, String body) {}

    /** Minimal strict JSON parser for PostgREST responses and metadata tokens. */
    private static final class JsonParser {
        private final String s;
        private int i;

        JsonParser(String s) { this.s = s == null ? "" : s; }

        Object parse() throws SQLException {
            skipWs();
            Object v = value();
            skipWs();
            return v;
        }

        private Object value() throws SQLException {
            skipWs();
            if (i >= s.length()) throw new SQLException("Unexpected end of JSON");
            char c = s.charAt(i);
            return switch (c) {
                case '{' -> object();
                case '[' -> array();
                case '"' -> string();
                case 't' -> literal("true", Boolean.TRUE);
                case 'f' -> literal("false", Boolean.FALSE);
                case 'n' -> literal("null", null);
                default -> number();
            };
        }

        private Map<String, Object> object() throws SQLException {
            i++; // '{'
            Map<String, Object> map = new LinkedHashMap<>();
            skipWs();
            if (i < s.length() && s.charAt(i) == '}') { i++; return map; }
            while (i < s.length()) {
                skipWs();
                String key = string();
                skipWs();
                if (i >= s.length() || s.charAt(i) != ':') throw new SQLException("Expected ':' in JSON object");
                i++;
                map.put(key, value());
                skipWs();
                if (i < s.length() && s.charAt(i) == ',') { i++; continue; }
                if (i < s.length() && s.charAt(i) == '}') { i++; return map; }
                throw new SQLException("Expected ',' or '}' in JSON object");
            }
            throw new SQLException("Unterminated JSON object");
        }

        private List<Object> array() throws SQLException {
            i++; // '['
            List<Object> list = new ArrayList<>();
            skipWs();
            if (i < s.length() && s.charAt(i) == ']') { i++; return list; }
            while (i < s.length()) {
                list.add(value());
                skipWs();
                if (i < s.length() && s.charAt(i) == ',') { i++; continue; }
                if (i < s.length() && s.charAt(i) == ']') { i++; return list; }
                throw new SQLException("Expected ',' or ']' in JSON array");
            }
            throw new SQLException("Unterminated JSON array");
        }

        private String string() throws SQLException {
            if (i >= s.length() || s.charAt(i) != '"') throw new SQLException("Expected '\"' in JSON");
            i++;
            StringBuilder sb = new StringBuilder();
            while (i < s.length()) {
                char c = s.charAt(i++);
                if (c == '"') return sb.toString();
                if (c == '\\') {
                    if (i >= s.length()) throw new SQLException("Truncated JSON escape");
                    char esc = s.charAt(i++);
                    switch (esc) {
                        case '"', '\\', '/' -> sb.append(esc);
                        case 'b' -> sb.append('\b');
                        case 'f' -> sb.append('\f');
                        case 'n' -> sb.append('\n');
                        case 'r' -> sb.append('\r');
                        case 't' -> sb.append('\t');
                        case 'u' -> {
                            if (i + 4 > s.length()) throw new SQLException("Invalid unicode escape");
                            sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                            i += 4;
                        }
                        default -> throw new SQLException("Unknown JSON escape: " + esc);
                    }
                } else {
                    sb.append(c);
                }
            }
            throw new SQLException("Unterminated JSON string");
        }

        private Object literal(String expected, Object val) throws SQLException {
            if (!s.startsWith(expected, i)) throw new SQLException("Expected " + expected);
            i += expected.length();
            return val;
        }

        private Number number() throws SQLException {
            int start = i;
            if (i < s.length() && s.charAt(i) == '-') i++;
            while (i < s.length() && Character.isDigit(s.charAt(i))) i++;
            boolean isFloat = false;
            if (i < s.length() && s.charAt(i) == '.') {
                isFloat = true; i++;
                while (i < s.length() && Character.isDigit(s.charAt(i))) i++;
            }
            if (i < s.length() && (s.charAt(i) == 'e' || s.charAt(i) == 'E')) {
                isFloat = true; i++;
                if (i < s.length() && (s.charAt(i) == '+' || s.charAt(i) == '-')) i++;
                while (i < s.length() && Character.isDigit(s.charAt(i))) i++;
            }
            String token = s.substring(start, i);
            try {
                return isFloat ? Double.valueOf(token) : Long.valueOf(token);
            } catch (NumberFormatException e) {
                throw new SQLException("Invalid JSON number: " + token, e);
            }
        }

        private void skipWs() {
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        }
    }
}
