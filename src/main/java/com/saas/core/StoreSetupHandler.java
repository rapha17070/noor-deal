
package com.saas.core;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;

public class StoreSetupHandler implements HttpHandler {

    private final RessellerRespiratory repository =
            new RessellerRespiratory();

    @Override
    public void handle(HttpExchange exchange) throws IOException {

        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, failure("Method not allowed"));
            return;
        }

        // Authenticate reseller
        String authorization =
                exchange.getRequestHeaders().getFirst("Authorization");

        if (authorization == null || 
                !authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
            sendJson(exchange, 401, failure("Authentication required"));
            return;
        }

        String token = authorization.substring(7).trim();
        Long resellerId = SessionManager.resellerIdFor(token);

        if (resellerId == null) {
            sendJson(exchange, 401, failure("Invalid or expired session"));
            return;
        }

        try (InputStream input = exchange.getRequestBody()) {

            byte[] bytes = input.readNBytes(64 * 1024 + 1);

            if (bytes.length > 64 * 1024) {
                sendJson(exchange, 413, failure("Request body is too large"));
                return;
            }

            JSONObject body;

            try {
                body = new JSONObject(
                        new String(bytes, StandardCharsets.UTF_8));
            } catch (Exception e) {
                sendJson(exchange, 400, failure("Invalid JSON body"));
                return;
            }

            String storeName = body.optString("storeName").trim();
            String storeSlug = body.optString("storeSlug").trim();

            // Validate store name
            if (storeName.isBlank() || storeName.length() > 120) {
                sendJson(exchange, 400,
                        failure("Store name is required and must not exceed 120 characters"));
                return;
            }

            // Validate store slug
            if (storeSlug.isBlank() ||
                    storeSlug.length() > 80 ||
                    !storeSlug.matches("[a-z0-9]+(-[a-z0-9]+)*")) {

                sendJson(exchange, 400,
                        failure("Invalid store slug. Use lowercase letters, numbers and hyphens"));
                return;
            }

            try {
                ResellerAccount updated =
                        repository.updateStorefront(
                                resellerId,
                                storeName,
                                storeSlug
                        );

                if (updated == null) {
                    sendJson(exchange, 404,
                            failure("Reseller account not found"));
                    return;
                }

                JSONObject store = new JSONObject()
                        .put("name", updated.getStoreName())
                        .put("slug", updated.getStoreSlug())
                        .put("url", "/store/" + updated.getStoreSlug());

                sendJson(exchange, 200,
                        new JSONObject()
                                .put("success", true)
                                .put("message", "Storefront saved successfully")
                                .put("store", store));

            } catch (SQLException e) {

                if ("23505".equals(e.getSQLState())) {
                    sendJson(exchange, 409,
                            failure("This store URL is already taken"));
                    return;
                }

                throw e;
            }

        } catch (Exception e) {
            System.err.println(
                    "[STORE SETUP FAILED] "
                    + e.getClass().getSimpleName()
                    + ": " + e.getMessage()
            );

            sendJson(exchange, 500,
                    failure("Unable to save storefront"));
        }
    }

    private JSONObject failure(String message) {
        return new JSONObject()
                .put("success", false)
                .put("message", message);
    }

    private void sendJson(
            HttpExchange exchange,
            int status,
            JSONObject response
    ) throws IOException {

        byte[] bytes = response.toString()
                .getBytes(StandardCharsets.UTF_8);

        exchange.getResponseHeaders().set(
                "Content-Type", "application/json; charset=UTF-8");

        exchange.getResponseHeaders().set("Cache-Control", "no-store");

        exchange.sendResponseHeaders(status, bytes.length);

        try (var output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }
}
