package com.yunshang.xunli.web;

import com.yunshang.xunli.db.FirebaseSqlClient;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.*;

/** Persistent account credentials and revocable sessions, separate from journey data. */
public final class AuthStore implements AutoCloseable {
    public record User(String id, String username) {}
    public record Login(User user, String token) {}
    private record CachedSession(User user, long expiresAt, long cachedAt) {}

    private static final int ITERATIONS = 600_000;
    private static final long SESSION_LIFETIME = Duration.ofDays(7).toMillis();
    private static final long SESSION_CACHE_TTL = Duration.ofSeconds(60).toMillis();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final byte[] DUMMY_SALT = randomBytes(16);
    private static final byte[] DUMMY_HASH = new byte[32];
    private final Connection connection;
    private final FirebaseSqlClient sql;
    private final Map<String, CachedSession> sessionCache = new HashMap<>();

    public AuthStore(FirebaseSqlClient sql) throws SQLException {
        this.connection = null;
        this.sql = Objects.requireNonNull(sql, "sql");
        try {
            cleanupExpired(System.currentTimeMillis());
        } catch (SQLException e) {
            System.err.println("Initial session cleanup skipped: " + e.getMessage());
        }
    }

    public AuthStore(Path file) throws SQLException {
        this.sql = null;
        try {
            Path absolute = file.toAbsolutePath();
            Files.createDirectories(absolute.getParent());
            connection = DriverManager.getConnection("jdbc:sqlite:" + absolute);
        } catch (IOException | SQLException e) {
            throw unavailable();
        }
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA busy_timeout=5000");
            statement.execute("PRAGMA journal_mode=WAL");
            statement.execute("PRAGMA foreign_keys=ON");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS users (
                        id TEXT PRIMARY KEY NOT NULL,
                        username TEXT NOT NULL,
                        username_key TEXT NOT NULL UNIQUE,
                        salt BLOB NOT NULL CHECK(length(salt)=16),
                        password_hash BLOB NOT NULL CHECK(length(password_hash)=32),
                        iterations INTEGER NOT NULL CHECK(iterations>=600000)
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS sessions (
                        token_hash BLOB PRIMARY KEY NOT NULL CHECK(length(token_hash)=32),
                        user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                        created_at INTEGER NOT NULL,
                        expires_at INTEGER NOT NULL
                    )
                    """);
            statement.execute("CREATE INDEX IF NOT EXISTS sessions_user_created ON sessions(user_id,created_at)");
            statement.execute("CREATE INDEX IF NOT EXISTS sessions_expiry ON sessions(expires_at)");
            cleanupExpired(System.currentTimeMillis());
        } catch (SQLException e) {
            try { connection.close(); } catch (SQLException ignored) { }
            throw unavailable();
        }
    }

    public synchronized Login register(String username, String password) throws SQLException {
        String displayName = validateUsername(username);
        validatePassword(password);
        byte[] salt = randomBytes(16);
        byte[] hash = passwordHash(password, salt, ITERATIONS);
        User user = new User(UUID.randomUUID().toString(), displayName);
        try {
            if (sql != null) {
                Map<String, Object> row = Json.object(
                        "id", user.id(),
                        "username", user.username(),
                        "username_key", usernameKey(displayName),
                        "salt_b64", b64(salt),
                        "hash_b64", b64(hash),
                        "iterations", ITERATIONS
                );
                List<Map<String, Object>> inserted = sql.postJson(
                        "accounts?on_conflict=username_key",
                        List.of(row),
                        "resolution=ignore-duplicates,return=representation");
                if (inserted.isEmpty()) {
                    throw new IllegalArgumentException("该用户名已被使用，请换一个用户名");
                }
                return createSession(user);
            }
            return transaction(() -> {
                try (PreparedStatement statement = connection.prepareStatement("""
                        INSERT INTO users(id,username,username_key,salt,password_hash,iterations)
                        VALUES(?,?,?,?,?,?) ON CONFLICT(username_key) DO NOTHING
                        """)) {
                    statement.setString(1, user.id());
                    statement.setString(2, user.username());
                    statement.setString(3, usernameKey(displayName));
                    statement.setBytes(4, salt);
                    statement.setBytes(5, hash);
                    statement.setInt(6, ITERATIONS);
                    if (statement.executeUpdate() == 0) {
                        throw new IllegalArgumentException("该用户名已被使用，请换一个用户名");
                    }
                }
                return createSession(user);
            });
        } catch (SQLException e) {
            throw unavailable();
        } finally {
            Arrays.fill(hash, (byte) 0);
        }
    }

    public synchronized Login login(String username, String password) throws SQLException {
        String name = validateUsername(username);
        validatePassword(password);
        try {
            User user = null;
            byte[] salt = DUMMY_SALT;
            byte[] expected = DUMMY_HASH;
            int iterations = ITERATIONS;
            if (sql != null) {
                List<Map<String, Object>> rows = sql.getList(
                        "accounts?username_key=eq." + FirebaseSqlClient.urlEncode(usernameKey(name))
                                + "&select=id,username,salt_b64,hash_b64,iterations&limit=1");
                if (!rows.isEmpty()) {
                    Map<String, Object> row = rows.get(0);
                    user = new User(FirebaseSqlClient.str(row, "id"), FirebaseSqlClient.str(row, "username"));
                    salt = unb64(FirebaseSqlClient.str(row, "salt_b64"));
                    expected = unb64(FirebaseSqlClient.str(row, "hash_b64"));
                    iterations = (int) FirebaseSqlClient.num(row, "iterations", ITERATIONS);
                }
            } else {
                try (PreparedStatement statement = connection.prepareStatement(
                        "SELECT id,username,salt,password_hash,iterations FROM users WHERE username_key=?")) {
                    statement.setString(1, usernameKey(name));
                    try (ResultSet rows = statement.executeQuery()) {
                        if (rows.next()) {
                            user = new User(rows.getString(1), rows.getString(2));
                            salt = rows.getBytes(3);
                            expected = rows.getBytes(4);
                            iterations = rows.getInt(5);
                        }
                    }
                }
            }
            // Unknown usernames incur the same PBKDF2 work and comparison as existing users.
            byte[] actual = passwordHash(password, salt, iterations);
            boolean matches = MessageDigest.isEqual(expected, actual);
            Arrays.fill(actual, (byte) 0);
            if (user == null || !matches) throw new IllegalArgumentException("用户名或密码不正确");
            User authenticated = user;
            if (sql != null) return createSession(authenticated);
            return transaction(() -> createSession(authenticated));
        } catch (SQLException e) {
            throw unavailable();
        }
    }

    @SuppressWarnings("unchecked")
    public synchronized User authenticate(String rawToken) throws SQLException {
        if (!validToken(rawToken)) return null;
        try {
            long now = System.currentTimeMillis();
            if (sql != null) {
                String hashKey = b64(tokenHash(rawToken));
                CachedSession cached = sessionCache.get(hashKey);
                if (cached != null) {
                    if (cached.expiresAt() <= now) {
                        sessionCache.remove(hashKey);
                        return null;
                    }
                    if (now - cached.cachedAt() < SESSION_CACHE_TTL) {
                        return cached.user();
                    }
                }
                List<Map<String, Object>> rows = sql.getList(
                        "sessions?token_hash_b64=eq." + hashKey
                                + "&expires_at=gt." + now
                                + "&select=expires_at,accounts(id,username)&limit=1");
                if (rows.isEmpty()) {
                    sessionCache.remove(hashKey);
                    return null;
                }
                Map<String, Object> row = rows.get(0);
                Object acctObj = row.get("accounts");
                if (!(acctObj instanceof Map<?, ?> acctMap)) return null;
                Map<String, Object> acct = (Map<String, Object>) acctMap;
                User u = new User(FirebaseSqlClient.str(acct, "id"), FirebaseSqlClient.str(acct, "username"));
                long expiresAt = FirebaseSqlClient.num(row, "expires_at", now + SESSION_CACHE_TTL);
                sessionCache.put(hashKey, new CachedSession(u, expiresAt, now));
                return u;
            }
            cleanupExpired(now);
            try (PreparedStatement statement = connection.prepareStatement("""
                    SELECT users.id,users.username FROM sessions
                    JOIN users ON users.id=sessions.user_id
                    WHERE sessions.token_hash=? AND sessions.expires_at>?
                    """)) {
                statement.setBytes(1, tokenHash(rawToken));
                statement.setLong(2, now);
                try (ResultSet rows = statement.executeQuery()) {
                    return rows.next() ? new User(rows.getString(1), rows.getString(2)) : null;
                }
            }
        } catch (SQLException e) {
            throw unavailable();
        }
    }

    public synchronized void logout(String rawToken) throws SQLException {
        if (!validToken(rawToken)) return;
        try {
            if (sql != null) {
                String hashKey = b64(tokenHash(rawToken));
                sessionCache.remove(hashKey);
                sql.delete("sessions?token_hash_b64=eq." + hashKey);
                return;
            }
            try (PreparedStatement statement = connection.prepareStatement("DELETE FROM sessions WHERE token_hash=?")) {
                statement.setBytes(1, tokenHash(rawToken));
                statement.executeUpdate();
            }
        } catch (SQLException e) {
            throw unavailable();
        }
    }

    private Login createSession(User user) throws SQLException {
        long now = System.currentTimeMillis();
        long expiresAt = now + SESSION_LIFETIME;
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes(32));
        if (sql != null) {
            String hashKey = b64(tokenHash(token));
            Map<String, Object> row = Json.object(
                    "token_hash_b64", hashKey,
                    "user_id", user.id(),
                    "created_at", now,
                    "expires_at", expiresAt
            );
            sql.postJson("sessions", List.of(row), "return=minimal");
            sessionCache.put(hashKey, new CachedSession(user, expiresAt, now));
            try {
                cleanupExpired(now);
                List<Map<String, Object>> excess = sql.getList(
                        "sessions?user_id=eq." + FirebaseSqlClient.urlEncode(user.id())
                                + "&select=token_hash_b64&order=created_at.desc&offset=10");
                if (!excess.isEmpty()) {
                    StringBuilder inList = new StringBuilder();
                    for (Map<String, Object> item : excess) {
                        String oldHash = FirebaseSqlClient.str(item, "token_hash_b64");
                        if (oldHash != null && !oldHash.isBlank()) {
                            sessionCache.remove(oldHash);
                            if (inList.length() > 0) inList.append(',');
                            inList.append(oldHash);
                        }
                    }
                    if (inList.length() > 0) {
                        sql.delete("sessions?token_hash_b64=in.(" + inList + ")");
                    }
                }
            } catch (SQLException ignored) {
            }
            return new Login(user, token);
        }
        cleanupExpired(now);
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO sessions(token_hash,user_id,created_at,expires_at) VALUES(?,?,?,?)")) {
            statement.setBytes(1, tokenHash(token));
            statement.setString(2, user.id());
            statement.setLong(3, now);
            statement.setLong(4, expiresAt);
            statement.executeUpdate();
        }
        try (PreparedStatement statement = connection.prepareStatement("""
                DELETE FROM sessions WHERE user_id=? AND token_hash NOT IN (
                    SELECT token_hash FROM sessions WHERE user_id=?
                    ORDER BY created_at DESC,rowid DESC LIMIT 10
                )
                """)) {
            statement.setString(1, user.id());
            statement.setString(2, user.id());
            statement.executeUpdate();
        }
        return new Login(user, token);
    }

    private void cleanupExpired(long now) throws SQLException {
        if (sql != null) {
            sql.delete("sessions?expires_at=lte." + now);
            return;
        }
        try (PreparedStatement statement = connection.prepareStatement("DELETE FROM sessions WHERE expires_at<=?")) {
            statement.setLong(1, now);
            statement.executeUpdate();
        }
    }

    private interface SqlAction<T> { T run() throws SQLException; }

    private <T> T transaction(SqlAction<T> action) throws SQLException {
        connection.setAutoCommit(false);
        try {
            T result = action.run();
            connection.commit();
            return result;
        } catch (SQLException | RuntimeException e) {
            try { connection.rollback(); } catch (SQLException ignored) { }
            throw e;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    private static String validateUsername(String username) {
        String normalized = username == null ? "" : username.trim();
        if (!normalized.matches("[a-zA-Z0-9_\\u4e00-\\u9fff-]{2,32}")) {
            throw new IllegalArgumentException("用户名需为 2 至 32 位，只能包含中文、英文字母、数字、下划线和短横线");
        }
        return normalized;
    }

    private static String usernameKey(String username) {
        return username.toLowerCase(Locale.ROOT);
    }

    private static void validatePassword(String password) {
        if (password == null || password.length() < 8 || password.length() > 128) {
            throw new IllegalArgumentException("密码长度需为 8 至 128 位");
        }
    }

    private static byte[] passwordHash(String password, byte[] salt, int iterations) {
        char[] chars = password.toCharArray();
        PBEKeySpec specification = new PBEKeySpec(chars, salt, iterations, 256);
        Arrays.fill(chars, '\0');
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(specification).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("密码校验服务暂时不可用");
        } finally {
            specification.clearPassword();
        }
    }

    private static byte[] randomBytes(int length) {
        byte[] bytes = new byte[length];
        RANDOM.nextBytes(bytes);
        return bytes;
    }

    private static boolean validToken(String token) {
        return token != null && token.matches("[A-Za-z0-9_-]{43}");
    }

    private static byte[] tokenHash(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("登录校验服务暂时不可用");
        }
    }

    private static String b64(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static byte[] unb64(String text) {
        return Base64.getUrlDecoder().decode(text);
    }

    private static SQLException unavailable() {
        return new SQLException("账户服务暂时不可用，请稍后重试");
    }

    @Override
    public synchronized void close() throws SQLException {
        if (connection == null) return;
        try {
            connection.close();
        } catch (SQLException e) {
            throw unavailable();
        }
    }
}
