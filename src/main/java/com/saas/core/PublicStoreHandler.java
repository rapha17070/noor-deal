package com.saas.core;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;

public class PublicStoreHandler implements HttpHandler {

    private final RessellerRespiratory accountRepository =
            new RessellerRespiratory();

    private final ProductRepository productRepository =
            new ProductRepository();

    @Override
    public void handle(HttpExchange exchange) throws IOException {

        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            send(exchange, 405, failure("Method not allowed"));
            return;
        }

        String path = exchange.getRequestURI().getPath();
        String prefix = "/api/public/stores/";

        if (!path.startsWith(prefix)) {
            send(exchange, 404, failure("Store not found"));
            return;
        }

        String slug = path.substring(prefix.length());

        if (slug.isBlank() || slug.contains("/")) {
            send(exchange, 400, failure("Invalid store URL"));
            return;
        }

        try {
            ResellerAccount account =
                    accountRepository.findByStoreSlug(slug);

            if (account == null ||
                    !"ACTIVE".equals(account.getAccountStatus())) {
                send(exchange, 404, failure("Store not found"));
                return;
            }

            JSONArray products = new JSONArray();

            for (Product product :
                    productRepository.findAllForReseller(account.getId())) {

                JSONObject item = new JSONObject()
                        .put("id", product.id())
                        .put("name", product.name())
                        .put("description", product.description())
                        .put("price", product.price())
                        .put("quantity", product.quantity())
                        .put("sizes", new JSONArray(product.sizes()))
                        .put("colors", new JSONArray(product.colors()))
                        .put("images", new JSONArray(product.imageUrls()))
                        .put("createdAt", product.createdAt().toString());

                products.put(item);
            }

            JSONObject response = new JSONObject()
                    .put("success", true)
                    .put("store", new JSONObject()
                            .put("name", account.getStoreName())
                            .put("slug", account.getStoreSlug()))
                    .put("products", products);

            send(exchange, 200, response);

        } catch (SQLException e) {
            System.err.println(
                    "[PUBLIC STORE] " + e.getMessage());

            send(exchange, 500,
                    failure("Unable to load storefront"));
        }
    }

    private JSONObject failure(String message) {
        return new JSONObject()
                .put("success", false)
                .put("message", message);
    }

    private void send(
            HttpExchange exchange,
            int status,
            JSONObject response
    ) throws IOException {

        byte[] bytes = response.toString()
                .getBytes(StandardCharsets.UTF_8);

        exchange.getResponseHeaders().set(
                "Content-Type", "application/json; charset=UTF-8");

        exchange.getResponseHeaders().set(
                "Cache-Control", "no-store");

        exchange.sendResponseHeaders(status, bytes.length);

        try (var output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }
}