package com.saas.core;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Routes (register all three contexts to one instance):
 *   POST /api/public/orders/{slug}      buyer places an order (no login)
 *   GET  /api/orders                    seller lists orders
 *   PUT  /api/orders/{id}               seller changes status {"status":"PAID"}
 *   GET/PUT /api/payment-settings       seller e-Transfer details
 */
public class OrderHandler implements HttpHandler {
    private final OrderRepository orders = new OrderRepository();
    private final RessellerRespiratory accounts = new RessellerRespiratory();
    private static final Map<String, Deque<Long>> HITS = new ConcurrentHashMap<>();

    @Override public void handle(HttpExchange ex) throws IOException {
        try {
            String context = ex.getHttpContext().getPath();
            String method = ex.getRequestMethod().toUpperCase();
            if ("/api/public/orders/".equals(context)) { placeOrder(ex, method); return; }

            Long resellerId = authenticatedReseller(ex);
            if (resellerId == null) { send(ex, 401, error("Authentication required")); return; }

            if ("/api/payment-settings".equals(context)) {
                if ("GET".equals(method)) send(ex, 200, orders.getPayment(resellerId).put("success", true));
                else if ("PUT".equals(method) || "POST".equals(method)) {
                    JSONObject body = readJson(ex);
                    String email = body.optString("etransferEmail", "").trim();
                    String notes = body.optString("instructions", "").trim();
                    if (email.length() > 255 || (!email.isEmpty() && !email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")))
                        throw new IllegalArgumentException("Please enter a valid e-Transfer email");
                    if (notes.length() > 300) throw new IllegalArgumentException("Instructions are too long (300 characters max)");
                    orders.savePayment(resellerId, email, notes);
                    send(ex, 200, new JSONObject().put("success", true));
                } else send(ex, 405, error("Method not allowed"));
                return;
            }

            String suffix = ex.getRequestURI().getPath().substring("/api/orders".length());
            if (suffix.isEmpty() || "/".equals(suffix)) {
                if (!"GET".equals(method)) { send(ex, 405, error("Method not allowed")); return; }
                send(ex, 200, new JSONObject().put("success", true).put("orders", orders.list(resellerId)));
                return;
            }
            long orderId;
            try { orderId = Long.parseLong(suffix.substring(1)); }
            catch (NumberFormatException e) { send(ex, 400, error("Invalid order ID")); return; }
            if (!"PUT".equals(method) && !"PATCH".equals(method)) { send(ex, 405, error("Method not allowed")); return; }
            String status = readJson(ex).optString("status", "");
            if (!OrderRepository.STATUSES.contains(status)) throw new IllegalArgumentException("Invalid status");
            if (orders.updateStatus(resellerId, orderId, status)) send(ex, 200, new JSONObject().put("success", true));
            else send(ex, 404, error("Order not found"));
        } catch (IllegalArgumentException | JSONException e) {
            send(ex, 400, error(e instanceof JSONException ? "Invalid request" : e.getMessage()));
        } catch (Exception e) {
            System.err.println("[ORDER API] " + e.getClass().getSimpleName() + ": " + e.getMessage());
            send(ex, 500, error("Unable to process order request"));
        }
    }

    private void placeOrder(HttpExchange ex, String method) throws Exception {
        if (!"POST".equals(method)) { send(ex, 405, error("Method not allowed")); return; }
        String slug = ex.getRequestURI().getPath().substring("/api/public/orders/".length());
        if (!slug.matches("[a-z0-9]+(-[a-z0-9]+)*")) { send(ex, 400, error("Invalid store URL")); return; }
        if (limited(clientIp(ex))) { send(ex, 429, error("Too many orders from this connection. Please try again later.")); return; }
        ResellerAccount account = accounts.findByStoreSlug(slug);
        if (account == null || !"ACTIVE".equals(account.getAccountStatus())) { send(ex, 404, error("Store not found")); return; }

        JSONObject body = readJson(ex);
        String name = clip(body.optString("name", ""), 100, "Name");
        String phone = clip(body.optString("phone", ""), 30, "Phone");
        String address = clip(body.optString("address", ""), 300, "Delivery address");
        String note = body.optString("note", "").trim();
        if (note.length() > 300) throw new IllegalArgumentException("Note is too long (300 characters max)");
        if (phone.length() < 7) throw new IllegalArgumentException("Please enter a valid phone number");

        JSONArray array = body.optJSONArray("items");
        if (array == null || array.isEmpty() || array.length() > 30) throw new IllegalArgumentException("Your bag is empty");
        List<OrderRepository.Line> lines = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.getJSONObject(i);
            int quantity = item.getInt("quantity");
            if (quantity < 1 || quantity > 20) throw new IllegalArgumentException("Invalid quantity");
            lines.add(new OrderRepository.Line(item.getLong("productId"), quantity,
                    item.optString("size", "").trim(), item.optString("color", "").trim()));
        }
        for (OrderRepository.Line line : lines)
            if (line.size().length() > 40 || line.color().length() > 40) throw new IllegalArgumentException("Invalid option");

        JSONObject result = orders.placeOrder(account.getId(), name, phone, address, note, lines);
        result.put("success", true).put("payment", orders.getPayment(account.getId()));
        send(ex, 201, result);
    }

    private String clip(String value, int max, String label) {
        String v = value.trim();
        if (v.isEmpty() || v.length() > max) throw new IllegalArgumentException(label + " is required (maximum " + max + " characters)");
        return v;
    }
    private static boolean limited(String ip) {
        if (HITS.size() > 10_000) HITS.clear();
        long now = System.currentTimeMillis();
        Deque<Long> q = HITS.computeIfAbsent(ip, k -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && q.peekFirst() < now - 15 * 60 * 1000L) q.pollFirst();
            if (q.size() >= 8) return true;
            q.addLast(now);
            return false;
        }
    }
    private static String clientIp(HttpExchange ex) {
        InetAddress remote = ex.getRemoteAddress().getAddress();
        String forwarded = ex.getRequestHeaders().getFirst("X-Forwarded-For");
        if (remote.isLoopbackAddress() && forwarded != null && !forwarded.isBlank()) return forwarded.split(",")[0].trim();
        return remote.getHostAddress();
    }
    private Long authenticatedReseller(HttpExchange ex) {
        String header = ex.getRequestHeaders().getFirst("Authorization");
        if (header == null || !header.startsWith("Bearer ")) return null;
        return SessionManager.resellerIdFor(header.substring(7).trim());
    }
    private JSONObject readJson(HttpExchange ex) throws IOException {
        byte[] bytes = ex.getRequestBody().readNBytes(64 * 1024 + 1);
        if (bytes.length > 64 * 1024) throw new IllegalArgumentException("Request body is too large");
        return new JSONObject(new String(bytes, StandardCharsets.UTF_8));
    }
    private JSONObject error(String message) { return new JSONObject().put("success", false).put("message", message); }
    private void send(HttpExchange ex, int status, JSONObject json) throws IOException {
        byte[] bytes = json.toString().getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(status, bytes.length);
        try (var out = ex.getResponseBody()) { out.write(bytes); }
    }
}