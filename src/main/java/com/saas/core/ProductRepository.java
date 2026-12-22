package com.saas.core;

import java.math.BigDecimal;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class ProductRepository {
    public Product create(long resellerId, String name, String description, BigDecimal price,
                          int quantity, List<String> sizes, List<String> colors) throws SQLException {
        String sql = """
            INSERT INTO products (reseller_id, name, description, price, quantity, sizes, colors)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            RETURNING id, reseller_id, name, description, price, quantity, sizes, colors, created_at, updated_at
            """;
        try (Connection c = DatabaseManager.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, resellerId); ps.setString(2, name); ps.setString(3, description);
            ps.setBigDecimal(4, price); ps.setInt(5, quantity);
            ps.setArray(6, c.createArrayOf("text", sizes.toArray()));
            ps.setArray(7, c.createArrayOf("text", colors.toArray()));
            try (ResultSet rs = ps.executeQuery()) { if (rs.next()) return map(c, rs); }
        }
        throw new SQLException("Product insert returned no row");
    }

    public List<Product> findAllForReseller(long resellerId) throws SQLException {
        List<Product> products = new ArrayList<>();
        String sql = "SELECT * FROM products WHERE reseller_id = ? ORDER BY created_at DESC";
        try (Connection c = DatabaseManager.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, resellerId);
            try (ResultSet rs = ps.executeQuery()) { while (rs.next()) products.add(map(c, rs)); }
        }
        return products;
    }

    public Product findById(long resellerId, long productId) throws SQLException {
        String sql = "SELECT * FROM products WHERE reseller_id = ? AND id = ?";
        try (Connection c = DatabaseManager.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, resellerId); ps.setLong(2, productId);
            try (ResultSet rs = ps.executeQuery()) { return rs.next() ? map(c, rs) : null; }
        }
    }

    public Product update(long resellerId, long productId, String name, String description,
                          BigDecimal price, int quantity, List<String> sizes,
                          List<String> colors) throws SQLException {
        String sql = """
            UPDATE products SET name=?, description=?, price=?, quantity=?, sizes=?, colors=?, updated_at=CURRENT_TIMESTAMP
            WHERE reseller_id=? AND id=?
            RETURNING *
            """;
        try (Connection c = DatabaseManager.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, name); ps.setString(2, description); ps.setBigDecimal(3, price);
            ps.setInt(4, quantity); ps.setArray(5, c.createArrayOf("text", sizes.toArray()));
            ps.setArray(6, c.createArrayOf("text", colors.toArray()));
            ps.setLong(7, resellerId); ps.setLong(8, productId);
            try (ResultSet rs = ps.executeQuery()) { return rs.next() ? map(c, rs) : null; }
        }
    }

    public boolean delete(long resellerId, long productId) throws SQLException {
        try (Connection c = DatabaseManager.getConnection(); PreparedStatement ps = c.prepareStatement(
                "DELETE FROM products WHERE reseller_id=? AND id=?")) {
            ps.setLong(1, resellerId); ps.setLong(2, productId); return ps.executeUpdate() > 0;
        }
    }

    public record StoredImage(byte[] data, String contentType) {}
    private static volatile boolean imageColumnsReady = false;

    private static void ensureImageColumns(Connection c) throws SQLException {
        if (imageColumnsReady) return;
        try (Statement st = c.createStatement()) {
            st.execute("ALTER TABLE product_images ADD COLUMN IF NOT EXISTS content_type TEXT");
            st.execute("ALTER TABLE product_images ADD COLUMN IF NOT EXISTS data BYTEA");
        }
        imageColumnsReady = true;
    }

    /** Stores the image bytes in the database (works on hosts whose disk is wiped on every restart). */
    public boolean addImage(long resellerId, long productId, String relativePath, String contentType, byte[] data) throws SQLException {
        String sql = """
            INSERT INTO product_images (product_id, reseller_id, image_path, content_type, data)
            SELECT id, reseller_id, ?, ?, ? FROM products WHERE id=? AND reseller_id=?
            """;
        try (Connection c = DatabaseManager.getConnection()) {
            ensureImageColumns(c);
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, relativePath); ps.setString(2, contentType); ps.setBytes(3, data);
                ps.setLong(4, productId); ps.setLong(5, resellerId);
                return ps.executeUpdate() > 0;
            }
        }
    }

    public StoredImage findImage(String relativePath) throws SQLException {
        try (Connection c = DatabaseManager.getConnection()) {
            ensureImageColumns(c);
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT data, content_type FROM product_images WHERE image_path=? AND data IS NOT NULL")) {
                ps.setString(1, relativePath);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? new StoredImage(rs.getBytes(1), rs.getString(2)) : null;
                }
            }
        }
    }

    private Product map(Connection c, ResultSet rs) throws SQLException {
        long id = rs.getLong("id");
        List<String> imageUrls = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT image_path FROM product_images WHERE product_id=? ORDER BY id")) {
            ps.setLong(1, id);
            try (ResultSet images = ps.executeQuery()) {
                while (images.next()) imageUrls.add("/" + images.getString(1).replace('\\', '/'));
            }
        }
        return new Product(id, rs.getLong("reseller_id"), rs.getString("name"),
                rs.getString("description"), rs.getBigDecimal("price"), rs.getInt("quantity"),
                readArray(rs.getArray("sizes")), readArray(rs.getArray("colors")),
                rs.getTimestamp("created_at").toLocalDateTime(),
                rs.getTimestamp("updated_at").toLocalDateTime(), imageUrls);
    }

    private List<String> readArray(Array array) throws SQLException {
        List<String> values = new ArrayList<>();
        if (array == null) return values;
        Object[] raw = (Object[]) array.getArray();
        for (Object value : raw) if (value != null) values.add(value.toString());
        return values;
    }
}