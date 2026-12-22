package com.saas.core;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Database-backed bearer sessions. Sessions expire after 7 days and survive server restarts.
 * Only a SHA-256 hash of each token is stored, so a leaked database does not expose usable tokens.
 * Public API is unchanged: create(), resellerIdFor(), revoke().
 */
public final class SessionManager {
    private static final long SESSION_LIFETIME_MS = 7L * 24 * 60 * 60 * 1000;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static volatile boolean tableReady = false;

    private SessionManager() {}

    public static String create(long resellerId) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        long now = System.currentTimeMillis();

        try (Connection c = DatabaseManager.getConnection()) {
            ensureTable(c);
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO sessions (token_hash, reseller_id, expires_at) VALUES (?, ?, ?)")) {
                ps.setString(1, hash(token));
                ps.setLong(2, resellerId);
                ps.setTimestamp(3, new Timestamp(now + SESSION_LIFETIME_MS));
                ps.executeUpdate();
            }
            // Housekeeping: remove sessions that have already expired.
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM sessions WHERE expires_at < ?")) {
                ps.setTimestamp(1, new Timestamp(now));
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to create session", e);
        }
        return token;
    }

    /** Returns the reseller id for a valid token, or null if the token is unknown or expired. */
    public static Long resellerIdFor(String token) {
        if (token == null || token.isBlank()) return null;
        try (Connection c = DatabaseManager.getConnection()) {
            ensureTable(c);
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT reseller_id FROM sessions WHERE token_hash = ? AND expires_at > ?")) {
                ps.setString(1, hash(token));
                ps.setTimestamp(2, new Timestamp(System.currentTimeMillis()));
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getLong(1) : null;
                }
            }
        } catch (SQLException e) {
            // A database error is not the same as "not logged in": surface it as a 500, not a 401.
            throw new IllegalStateException("Unable to verify session", e);
        }
    }

    public static void revoke(String token) {
        if (token == null || token.isBlank()) return;
        try (Connection c = DatabaseManager.getConnection()) {
            ensureTable(c);
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM sessions WHERE token_hash = ?")) {
                ps.setString(1, hash(token));
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to revoke session", e);
        }
    }

    private static void ensureTable(Connection c) throws SQLException {
        if (tableReady) return;
        try (Statement st = c.createStatement()) {
            st.execute("""
                CREATE TABLE IF NOT EXISTS sessions (
                    token_hash  TEXT PRIMARY KEY,
                    reseller_id BIGINT NOT NULL,
                    expires_at  TIMESTAMP NOT NULL
                )
                """);
            st.execute("CREATE INDEX IF NOT EXISTS idx_sessions_expires ON sessions (expires_at)");
        }
        tableReady = true;
    }

    private static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}