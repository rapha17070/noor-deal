package com.saas.core;

import org.json.JSONArray;
import org.json.JSONObject;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

/** Orders, order lines and e-Transfer payment settings. Tables are created automatically on first use. */
public class OrderRepository {
    public record Line(long productId, int quantity, String size, String color) {}
    public static final List<String> STATUSES = List.of("WAITING_PAYMENT", "PAID", "DELIVERED", "CANCELLED");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static volatile boolean ready = false;

    private static void ensureTables(Connection c) throws SQLException {
        if (ready) return;
        try (Statement st = c.createStatement()) {
            st.execute("""
                CREATE TABLE IF NOT EXISTS orders (
                    id BIGSERIAL PRIMARY KEY, reseller_id BIGINT NOT NULL, order_code TEXT UNIQUE NOT NULL,
                    customer_name TEXT NOT NULL, phone TEXT NOT NULL, address TEXT NOT NULL, note TEXT,
                    total NUMERIC(12,2) NOT NULL DEFAULT 0, status TEXT NOT NULL DEFAULT 'WAITING_PAYMENT',
                    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP)""");
            st.execute("""
                CREATE TABLE IF NOT EXISTS order_items (
                    id BIGSERIAL PRIMARY KEY, order_id BIGINT NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
                    product_id BIGINT NOT NULL, name TEXT NOT NULL, size TEXT, color TEXT,
                    unit_price NUMERIC(12,2) NOT NULL, quantity INT NOT NULL)""");
            st.execute("""
                CREATE TABLE IF NOT EXISTS payment_settings (
                    reseller_id BIGINT PRIMARY KEY, etransfer_email TEXT, instructions TEXT)""");
            st.execute("CREATE INDEX IF NOT EXISTS idx_orders_reseller ON orders (reseller_id, created_at DESC)");
        }
        ready = true;
    }

    private static String newCode() {
        StringBuilder sb = new StringBuilder("ORD-");
        for (int i = 0; i < 6; i++) sb.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
        return sb.toString();
    }

    /** Places an order. Prices and stock always come from the database, never from the browser. */
    public JSONObject placeOrder(long resellerId, String name, String phone, String address, String note,
                                 List<Line> lines) throws SQLException {
        try (Connection c = DatabaseManager.getConnection()) {
            ensureTables(c);
            c.setAutoCommit(false);
            try {
                String code = newCode();
                long orderId;
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO orders (reseller_id, order_code, customer_name, phone, address, note) VALUES (?,?,?,?,?,?) RETURNING id")) {
                    ps.setLong(1, resellerId); ps.setString(2, code); ps.setString(3, name);
                    ps.setString(4, phone); ps.setString(5, address); ps.setString(6, note);
                    try (ResultSet rs = ps.executeQuery()) { rs.next(); orderId = rs.getLong(1); }
                }
                BigDecimal total = BigDecimal.ZERO;
                for (Line line : lines) {
                    String productName; BigDecimal price; int stock;
                    try (PreparedStatement ps = c.prepareStatement(
                            "SELECT name, price, quantity FROM products WHERE id=? AND reseller_id=? FOR UPDATE")) {
                        ps.setLong(1, line.productId()); ps.setLong(2, resellerId);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (!rs.next()) throw new IllegalArgumentException("A product in your bag is no longer available");
                            productName = rs.getString(1); price = rs.getBigDecimal(2); stock = rs.getInt(3);
                        }
                    }
                    if (stock < line.quantity()) {
                        throw new IllegalArgumentException(stock <= 0 ? productName + " is sold out" : "Only " + stock + " left of " + productName);
                    }
                    try (PreparedStatement ps = c.prepareStatement("UPDATE products SET quantity = quantity - ? WHERE id=?")) {
                        ps.setInt(1, line.quantity()); ps.setLong(2, line.productId()); ps.executeUpdate();
                    }
                    try (PreparedStatement ps = c.prepareStatement(
                            "INSERT INTO order_items (order_id, product_id, name, size, color, unit_price, quantity) VALUES (?,?,?,?,?,?,?)")) {
                        ps.setLong(1, orderId); ps.setLong(2, line.productId()); ps.setString(3, productName);
                        ps.setString(4, line.size()); ps.setString(5, line.color());
                        ps.setBigDecimal(6, price); ps.setInt(7, line.quantity()); ps.executeUpdate();
                    }
                    total = total.add(price.multiply(BigDecimal.valueOf(line.quantity())));
                }
                try (PreparedStatement ps = c.prepareStatement("UPDATE orders SET total=? WHERE id=?")) {
                    ps.setBigDecimal(1, total); ps.setLong(2, orderId); ps.executeUpdate();
                }
                c.commit();
                return new JSONObject().put("orderCode", code).put("total", total);
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        }
    }

    public JSONArray list(long resellerId) throws SQLException {
        JSONArray out = new JSONArray();
        try (Connection c = DatabaseManager.getConnection()) {
            ensureTables(c);
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT id, order_code, customer_name, phone, address, note, total, status, created_at FROM orders WHERE reseller_id=? ORDER BY created_at DESC LIMIT 200")) {
                ps.setLong(1, resellerId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        long id = rs.getLong("id");
                        out.put(new JSONObject().put("id", id).put("orderCode", rs.getString("order_code"))
                                .put("customerName", rs.getString("customer_name")).put("phone", rs.getString("phone"))
                                .put("address", rs.getString("address")).put("note", rs.getString("note") == null ? "" : rs.getString("note"))
                                .put("total", rs.getBigDecimal("total")).put("status", rs.getString("status"))
                                .put("createdAt", rs.getTimestamp("created_at").toLocalDateTime().toString())
                                .put("items", items(c, id)));
                    }
                }
            }
        }
        return out;
    }

    private JSONArray items(Connection c, long orderId) throws SQLException {
        JSONArray arr = new JSONArray();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT name, size, color, unit_price, quantity FROM order_items WHERE order_id=? ORDER BY id")) {
            ps.setLong(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) arr.put(new JSONObject().put("name", rs.getString(1))
                        .put("size", rs.getString(2) == null ? "" : rs.getString(2))
                        .put("color", rs.getString(3) == null ? "" : rs.getString(3))
                        .put("unitPrice", rs.getBigDecimal(4)).put("quantity", rs.getInt(5)));
            }
        }
        return arr;
    }

    /** Changes an order's status. Cancelling puts the stock back. A cancelled order is final. */
    public boolean updateStatus(long resellerId, long orderId, String status) throws SQLException {
        try (Connection c = DatabaseManager.getConnection()) {
            ensureTables(c);
            c.setAutoCommit(false);
            try {
                String current;
                try (PreparedStatement ps = c.prepareStatement("SELECT status FROM orders WHERE id=? AND reseller_id=? FOR UPDATE")) {
                    ps.setLong(1, orderId); ps.setLong(2, resellerId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) { c.rollback(); return false; }
                        current = rs.getString(1);
                    }
                }
                if ("CANCELLED".equals(current)) throw new IllegalArgumentException("A cancelled order cannot be changed");
                if ("CANCELLED".equals(status)) {
                    try (PreparedStatement ps = c.prepareStatement("""
                            UPDATE products p SET quantity = p.quantity + s.q
                            FROM (SELECT product_id, SUM(quantity) AS q FROM order_items WHERE order_id=? GROUP BY product_id) s
                            WHERE p.id = s.product_id AND p.reseller_id=?""")) {
                        ps.setLong(1, orderId); ps.setLong(2, resellerId); ps.executeUpdate();
                    }
                }
                try (PreparedStatement ps = c.prepareStatement("UPDATE orders SET status=? WHERE id=? AND reseller_id=?")) {
                    ps.setString(1, status); ps.setLong(2, orderId); ps.setLong(3, resellerId); ps.executeUpdate();
                }
                c.commit();
                return true;
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        }
    }

    public JSONObject getPayment(long resellerId) throws SQLException {
        try (Connection c = DatabaseManager.getConnection()) {
            ensureTables(c);
            try (PreparedStatement ps = c.prepareStatement("SELECT etransfer_email, instructions FROM payment_settings WHERE reseller_id=?")) {
                ps.setLong(1, resellerId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) return new JSONObject().put("etransferEmail", "").put("instructions", "");
                    return new JSONObject().put("etransferEmail", rs.getString(1) == null ? "" : rs.getString(1))
                            .put("instructions", rs.getString(2) == null ? "" : rs.getString(2));
                }
            }
        }
    }

    public void savePayment(long resellerId, String email, String instructions) throws SQLException {
        try (Connection c = DatabaseManager.getConnection()) {
            ensureTables(c);
            try (PreparedStatement ps = c.prepareStatement("""
                    INSERT INTO payment_settings (reseller_id, etransfer_email, instructions) VALUES (?,?,?)
                    ON CONFLICT (reseller_id) DO UPDATE SET etransfer_email = EXCLUDED.etransfer_email, instructions = EXCLUDED.instructions""")) {
                ps.setLong(1, resellerId); ps.setString(2, email); ps.setString(3, instructions); ps.executeUpdate();
            }
        }
    }
}