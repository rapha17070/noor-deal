package com.saas.core;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.net.InetAddress;
import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Replacement for the existing class. Keeps current register/login behavior and adds a bearer token on login. */
public class AunthenticationHandler implements HttpHandler {
    private final RessellerRespiratory repository;
    private final PasswordService passwordService;

    public AunthenticationHandler(RessellerRespiratory repository, PasswordService passwordService) {
        this.repository = repository; this.passwordService = passwordService;
    }
    public AunthenticationHandler() { this(new RessellerRespiratory(), new PasswordService()); }

    @Override public void handle(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, new JSONObject().put("success", false).put("message", "Method not allowed")); return;
        }
        if ("/api/auth/logout".equals(exchange.getHttpContext().getPath())) { logout(exchange); return; }
        try (InputStream input = exchange.getRequestBody()) {
            byte[] bytes = input.readNBytes(64 * 1024 + 1);
            if (bytes.length > 64 * 1024) { sendJson(exchange, 413, failure("Request body is too large")); return; }
            JSONObject body = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            String path = exchange.getHttpContext().getPath();
            String email = body.optString("email").trim().toLowerCase();
            String password = body.optString("password");
            if (email.isBlank() || password.isBlank()) {
                sendJson(exchange, 400, failure("Email and password are required")); return;
            }
            if ("/api/auth/register".equals(path)) register(exchange, email, password);
            else if ("/api/auth/login".equals(path)) login(exchange, email, password);
            else sendJson(exchange, 404, failure("Endpoint not found"));
        } catch (Exception e) {
            System.err.println("[AUTH REQUEST FAILED] " + e.getClass().getSimpleName() + ": " + e.getMessage());
            sendJson(exchange, 500, failure("Unable to process account request"));
        }
    }

    private void register(HttpExchange exchange, String email, String password) throws Exception {
        String ip = clientIp(exchange);
        if (tooMany("reg:" + ip, 10)) { sendJson(exchange, 429, failure("Too many attempts. Please try again in 15 minutes.")); return; }
        recordFailure("reg:" + ip);
        if (!email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) { sendJson(exchange, 400, failure("Please enter a valid email address")); return; }
        if (password.length() > 128) { sendJson(exchange, 400, failure("Password must be at most 128 characters")); return; }
        if (email.length() > 255 || password.length() < 8) {
            sendJson(exchange, 400, failure("Email must be at most 255 characters and password at least 8 characters")); return;
        }
        if (repository.findByEmail(email) != null) { sendJson(exchange, 409, failure("Email is already registered")); return; }
        String hash = passwordService.hashPassword(password);
        ResellerAccount account =
        new ResellerAccount(0, email, hash, null,
                "ACTIVE", null, null);
        try {
            ResellerAccount created = repository.createAccount(account);
            String token = SessionManager.create(created.getId());
            sendJson(exchange, 201, new JSONObject().put("success", true).put("message", "Account created successfully")
                    .put("token", token).put("tokenType", "Bearer").put("expiresInSeconds", 604800)
                    .put("account", new JSONObject().put("id", created.getId()).put("email", created.getEmail()).put("status", created.getAccountStatus())));
        } catch (SQLException e) {
            sendJson(exchange, 409, failure("Account could not be created"));
        }
    }

    private void login(HttpExchange exchange, String email, String password) throws Exception {
        String ip = clientIp(exchange);
        if (tooMany("email:" + email, 5) || tooMany("ip:" + ip, 20)) {
            sendJson(exchange, 429, failure("Too many attempts. Please try again in 15 minutes.")); return;
        }
        ResellerAccount account = repository.findByEmail(email);
        if (account == null || !passwordService.verifyPassword(password, account.getPasswordHash())) {
            recordFailure("email:" + email); recordFailure("ip:" + ip);
            sendJson(exchange, 401, failure("Invalid email or password")); return;
        }
        clearFailures("email:" + email);
        if (!"ACTIVE".equals(account.getAccountStatus())) { sendJson(exchange, 403, failure("Account is not active")); return; }
        String token = SessionManager.create(account.getId());
        sendJson(exchange, 200, new JSONObject().put("success", true).put("message", "Login successful")
                .put("token", token).put("tokenType", "Bearer").put("expiresInSeconds", 604800)
                .put("account", new JSONObject().put("id", account.getId()).put("email", account.getEmail()).put("status", account.getAccountStatus())));
    }
    private static final long WINDOW_MS = 15 * 60 * 1000L;
    private static final Map<String, Deque<Long>> ATTEMPTS = new ConcurrentHashMap<>();

    private static boolean tooMany(String key, int limit) {
        Deque<Long> q = ATTEMPTS.get(key);
        if (q == null) return false;
        long cutoff = System.currentTimeMillis() - WINDOW_MS;
        synchronized (q) {
            while (!q.isEmpty() && q.peekFirst() < cutoff) q.pollFirst();
            return q.size() >= limit;
        }
    }
    private static void recordFailure(String key) {
        if (ATTEMPTS.size() > 10_000) pruneAttempts();
        Deque<Long> q = ATTEMPTS.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (q) { q.addLast(System.currentTimeMillis()); }
    }
    private static void clearFailures(String key) { ATTEMPTS.remove(key); }
    private static void pruneAttempts() {
        long cutoff = System.currentTimeMillis() - WINDOW_MS;
        ATTEMPTS.entrySet().removeIf(e -> {
            synchronized (e.getValue()) { Long last = e.getValue().peekLast(); return last == null || last < cutoff; }
        });
    }
    /** Uses X-Forwarded-For only when the request comes from this machine (your Caddy/Nginx proxy), so it cannot be spoofed from outside. */
    private static String clientIp(HttpExchange exchange) {
        InetAddress remote = exchange.getRemoteAddress().getAddress();
        String forwarded = exchange.getRequestHeaders().getFirst("X-Forwarded-For");
        if (remote.isLoopbackAddress() && forwarded != null && !forwarded.isBlank()) return forwarded.split(",")[0].trim();
        return remote.getHostAddress();
    }
    private void logout(HttpExchange exchange) throws IOException {
        try {
            String header = exchange.getRequestHeaders().getFirst("Authorization");
            if (header != null && header.startsWith("Bearer ")) SessionManager.revoke(header.substring(7).trim());
            sendJson(exchange, 200, new JSONObject().put("success", true).put("message", "Signed out"));
        } catch (Exception e) {
            System.err.println("[AUTH LOGOUT FAILED] " + e.getMessage());
            sendJson(exchange, 500, failure("Unable to sign out"));
        }
    }
    private JSONObject failure(String message) { return new JSONObject().put("success", false).put("message", message); }
    private void sendJson(HttpExchange exchange, int status, JSONObject response) throws IOException {
        byte[] bytes = response.toString().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, bytes.length);
        try (var output = exchange.getResponseBody()) { output.write(bytes); }
    }
}