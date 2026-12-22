package com.saas.core;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Authenticated MVP product API. Every write is scoped to the reseller in the bearer session. */
public class ProductHandler implements HttpHandler {
    private static final int MAX_IMAGE_BYTES = 5 * 1024 * 1024;
    private final ProductRepository repository = new ProductRepository();

    @Override public void handle(HttpExchange ex) throws IOException {
        try {
            Long resellerId = authenticatedReseller(ex);
            if (resellerId == null) { send(ex, 401, error("Authentication required")); return; }
            String path = ex.getRequestURI().getPath();
            String suffix = path.substring("/api/products".length());
            if (suffix.isEmpty() || "/".equals(suffix)) {
                if ("GET".equalsIgnoreCase(ex.getRequestMethod())) {
                    JSONArray list = new JSONArray();
                    for (Product p : repository.findAllForReseller(resellerId)) list.put(toJson(p));
                    send(ex, 200, new JSONObject().put("success", true).put("products", list));
                } else if ("POST".equalsIgnoreCase(ex.getRequestMethod())) {
                    JSONObject body = readJson(ex);
                    Product p = repository.create(resellerId, requiredText(body, "name"),
                            body.optString("description", ""), price(body), quantity(body),
                            stringList(body.optJSONArray("sizes")), stringList(body.optJSONArray("colors")));
                    send(ex, 201, new JSONObject().put("success", true).put("product", toJson(p)));
                } else methodNotAllowed(ex);
                return;
            }

            String[] parts = suffix.substring(1).split("/");
            long productId;
            try { productId = Long.parseLong(parts[0]); }
            catch (NumberFormatException e) { send(ex, 400, error("Invalid product ID")); return; }

            if (parts.length == 2 && "images".equals(parts[1]) && "POST".equalsIgnoreCase(ex.getRequestMethod())) {
                uploadImage(ex, resellerId, productId); return;
            }
            if (parts.length != 1) { send(ex, 404, error("Endpoint not found")); return; }

            if ("GET".equalsIgnoreCase(ex.getRequestMethod())) {
                Product p = repository.findById(resellerId, productId);
                if (p == null) send(ex, 404, error("Product not found"));
                else send(ex, 200, new JSONObject().put("success", true).put("product", toJson(p)));
            } else if ("PUT".equalsIgnoreCase(ex.getRequestMethod()) || "PATCH".equalsIgnoreCase(ex.getRequestMethod())) {
                JSONObject body = readJson(ex);
                Product p = repository.update(resellerId, productId, requiredText(body, "name"),
                        body.optString("description", ""), price(body), quantity(body),
                        stringList(body.optJSONArray("sizes")), stringList(body.optJSONArray("colors")));
                if (p == null) send(ex, 404, error("Product not found"));
                else send(ex, 200, new JSONObject().put("success", true).put("product", toJson(p)));
            } else if ("DELETE".equalsIgnoreCase(ex.getRequestMethod())) {
                if (repository.delete(resellerId, productId)) send(ex, 200, new JSONObject().put("success", true));
                else send(ex, 404, error("Product not found"));
            } else methodNotAllowed(ex);
        } catch (IllegalArgumentException e) {
            send(ex, 400, error(e.getMessage()));
        } catch (Exception e) {
            System.err.println("[PRODUCT API] " + e.getClass().getSimpleName() + ": " + e.getMessage());
            send(ex, 500, error("Unable to process product request"));
        }
    }

    private void uploadImage(HttpExchange ex, long resellerId, long productId) throws Exception {
        String contentType = ex.getRequestHeaders().getFirst("Content-Type");
        byte[] bytes = ex.getRequestBody().readNBytes(MAX_IMAGE_BYTES + 1);
        if (bytes.length == 0 || bytes.length > MAX_IMAGE_BYTES) { send(ex, 413, error("Image must be between 1 byte and 5 MB")); return; }
        String extension;
        if (starts(bytes, new byte[]{(byte)0xFF,(byte)0xD8,(byte)0xFF})) extension = "jpg";
        else if (starts(bytes, new byte[]{(byte)0x89,0x50,0x4E,0x47,0x0D,0x0A,0x1A,0x0A})) extension = "png";
        else if (bytes.length > 12 && new String(bytes, 0, 4, StandardCharsets.US_ASCII).equals("RIFF")
                && new String(bytes, 8, 4, StandardCharsets.US_ASCII).equals("WEBP")) extension = "webp";
        else { send(ex, 415, error("Only JPEG, PNG and WebP images are accepted")); return; }

        if (repository.findById(resellerId, productId) == null) { send(ex, 404, error("Product not found")); return; }
        String filename = UUID.randomUUID() + "." + extension;
        String relative = "uploads/products/" + productId + "/" + filename;
        String mime = "jpg".equals(extension) ? "image/jpeg" : "png".equals(extension) ? "image/png" : "image/webp";
        if (!repository.addImage(resellerId, productId, relative, mime, bytes)) { send(ex, 404, error("Product not found")); return; }
        send(ex, 201, new JSONObject().put("success", true).put("imageUrl", "/" + relative));
    }

    private Long authenticatedReseller(HttpExchange ex) {
        String header = ex.getRequestHeaders().getFirst("Authorization");
        if (header == null || !header.startsWith("Bearer ")) return null;
        return SessionManager.resellerIdFor(header.substring(7).trim());
    }
    private JSONObject readJson(HttpExchange ex) throws IOException {
        byte[] bytes = ex.getRequestBody().readNBytes(1024 * 1024 + 1);
        if (bytes.length > 1024 * 1024) throw new IllegalArgumentException("Request body is too large");
        return new JSONObject(new String(bytes, StandardCharsets.UTF_8));
    }
    private String requiredText(JSONObject body, String key) {
        String value = body.optString(key, "").trim();
        if (value.isBlank() || value.length() > 180) throw new IllegalArgumentException(key + " is required (maximum 180 characters)");
        return value;
    }
    private BigDecimal price(JSONObject body) {
        try { BigDecimal value = new BigDecimal(body.get("price").toString()); if (value.signum() < 0) throw new Exception(); return value; }
        catch (Exception e) { throw new IllegalArgumentException("A valid non-negative price is required"); }
    }
    private int quantity(JSONObject body) {
        int value = body.optInt("quantity", -1);
        if (value < 0) throw new IllegalArgumentException("Quantity must be zero or greater");
        return value;
    }
    private List<String> stringList(JSONArray array) {
        List<String> out = new ArrayList<>();
        if (array == null) return out;
        if (array.length() > 30) throw new IllegalArgumentException("Use no more than 30 values per list");
        for (int i=0; i<array.length(); i++) {
            String v = array.optString(i, "").trim();
            if (!v.isBlank() && v.length() <= 40 && !out.contains(v)) out.add(v);
        }
        return out;
    }
    private JSONObject toJson(Product p) {
        return new JSONObject().put("id", p.id()).put("name", p.name()).put("description", p.description())
                .put("price", p.price()).put("quantity", p.quantity()).put("sizes", new JSONArray(p.sizes()))
                .put("colors", new JSONArray(p.colors())).put("images", new JSONArray(p.imageUrls()))
                .put("createdAt", p.createdAt().toString()).put("updatedAt", p.updatedAt().toString());
    }
    private boolean starts(byte[] data, byte[] prefix) { if (data.length < prefix.length) return false; for (int i=0;i<prefix.length;i++) if (data[i]!=prefix[i]) return false; return true; }
    private JSONObject error(String message) { return new JSONObject().put("success", false).put("message", message); }
    private void methodNotAllowed(HttpExchange ex) throws IOException { send(ex, 405, error("Method not allowed")); }
    private void send(HttpExchange ex, int status, JSONObject json) throws IOException {
        byte[] bytes = json.toString().getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(status, bytes.length);
        try (var out = ex.getResponseBody()) { out.write(bytes); }
    }
}