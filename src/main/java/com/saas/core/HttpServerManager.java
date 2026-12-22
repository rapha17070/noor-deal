package com.saas.core;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.Executors;

/** Replacement for the existing manager; preserves /health and auth routes, adds product API and uploads. */
public class HttpServerManager {
    private HttpServer server;
    private final AunthenticationHandler authenticationHandler;
    private final ProductHandler productHandler;

    public HttpServerManager(AunthenticationHandler authenticationHandler) {
        this.authenticationHandler = authenticationHandler;
        this.productHandler = new ProductHandler();
    }
    public HttpServerManager() { this(new AunthenticationHandler()); }

    public void start(int port) throws IOException {
        server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/health", exchange -> {
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) { exchange.sendResponseHeaders(405, -1); return; }
            byte[] body = "{\"status\":\"UP\",\"application\":\"Snapstore\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) { out.write(body); }
        });
        server.createContext("/api/auth/register", authenticationHandler);
        server.createContext("/api/auth/login", authenticationHandler);
        server.createContext("/api/auth/logout", authenticationHandler);
        OrderHandler orderHandler = new OrderHandler();
        server.createContext("/api/orders", orderHandler);
        server.createContext("/api/payment-settings", orderHandler);
        server.createContext("/api/public/orders/", orderHandler);
        server.createContext("/api/products", productHandler);
        server.createContext("/api/public/stores/", new PublicStoreHandler());
       server.createContext("/uploads/", this::serveUpload);
server.createContext("/store/", this::serveStorefrontPage);
server.createContext("/", this::servePublicFile);
        server.createContext("/api/store/setup", new StoreSetupHandler());
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.start();
        System.out.println("Server started listening on port " + port);
    }

    private void serveUpload(com.sun.net.httpserver.HttpExchange ex) throws IOException {
        if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) { ex.sendResponseHeaders(405, -1); return; }
       String requestPath = ex.getRequestURI().getPath();
    String relativePath = requestPath.substring("/uploads/".length());
        try {
            ProductRepository.StoredImage image = new ProductRepository().findImage("uploads/" + relativePath);
            if (image != null) {
                ex.getResponseHeaders().set("Content-Type", image.contentType() == null ? "image/jpeg" : image.contentType());
                ex.getResponseHeaders().set("Cache-Control", "public, max-age=86400");
                ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
                ex.sendResponseHeaders(200, image.data().length);
                try (OutputStream out = ex.getResponseBody()) { out.write(image.data()); }
                return;
            }
        } catch (java.sql.SQLException e) {
            System.err.println("[IMAGE] " + e.getMessage());
            ex.sendResponseHeaders(500, -1);
            return;
        }
        serveFile(ex, Paths.get("uploads").toAbsolutePath().normalize(), relativePath);
    }



private void serveStorefrontPage(
        com.sun.net.httpserver.HttpExchange ex
) throws IOException {

    if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
        ex.sendResponseHeaders(405, -1);
        return;
    }

    String path = ex.getRequestURI().getPath();
    String prefix = "/store/";

    String slug = path.startsWith(prefix)
            ? path.substring(prefix.length())
            : "";

    if (!slug.matches("[a-z0-9]+(-[a-z0-9]+)*")) {
        ex.sendResponseHeaders(404, -1);
        return;
    }

    try {
        ResellerAccount account =
                new RessellerRespiratory().findByStoreSlug(slug);

        if (account == null ||
                !"ACTIVE".equals(account.getAccountStatus())) {
            ex.sendResponseHeaders(404, -1);
            return;
        }

        serveFile(
                ex,
                Paths.get("public").toAbsolutePath().normalize(),
                "index.html"
        );

    } catch (java.sql.SQLException e) {
        System.err.println("[STOREFRONT PAGE] " + e.getMessage());
        ex.sendResponseHeaders(500, -1);
    }
}

    private void servePublicFile(com.sun.net.httpserver.HttpExchange ex) throws IOException {
        if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) { ex.sendResponseHeaders(405, -1); return; }
        String requestPath = ex.getRequestURI().getPath();
        String relative = "/".equals(requestPath) ? "index.html" : requestPath.substring(1);
        serveFile(ex, Paths.get("public").toAbsolutePath().normalize(), relative);
    }
    private void serveFile(com.sun.net.httpserver.HttpExchange ex, Path root, String relative) throws IOException {
        Path file = root.resolve(relative).normalize();
        if (!file.startsWith(root) || !Files.isRegularFile(file)) { ex.sendResponseHeaders(404, -1); return; }
        String name = file.getFileName().toString().toLowerCase();
        String type = name.endsWith(".css") ? "text/css; charset=UTF-8"
                : name.endsWith(".js") ? "text/javascript; charset=UTF-8"
                : name.endsWith(".png") ? "image/png"
                : (name.endsWith(".jpg") || name.endsWith(".jpeg")) ? "image/jpeg"
                : name.endsWith(".webp") ? "image/webp"
                : name.endsWith(".svg") ? "image/svg+xml"
                : name.endsWith(".ico") ? "image/x-icon" : "text/html; charset=UTF-8";
        long size = Files.size(file);
        ex.getResponseHeaders().set("Content-Type", type);
        if (relative.startsWith("uploads/")) ex.getResponseHeaders().set("Cache-Control", "public, max-age=86400");
        ex.sendResponseHeaders(200, size);
        try (OutputStream out = ex.getResponseBody()) { Files.copy(file, out); }
    }
    public void stop() { if (server != null) server.stop(1); }
}