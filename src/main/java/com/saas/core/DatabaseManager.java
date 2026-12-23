package com.saas.core;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import io.github.cdimascio.dotenv.Dotenv;

import java.sql.Connection;
import java.sql.ResultSet;

public class DatabaseManager {
    private static HikariDataSource dataSource;

    static {
        try {
            System.out.println("??? [DATABASE INITIALIZATION] -> Accessing secure environment vault parameters...");


            Dotenv dotenv = Dotenv.configure().ignoreIfMissing().load();

            String dbUrl = System.getenv("DB_URL");
            if (dbUrl == null || dbUrl.isBlank()) dbUrl = dotenv.get("DB_URL");
            if (dbUrl == null || dbUrl.isBlank()) dbUrl = "jdbc:postgresql://localhost:5432/saas_db";

            String dbUser = System.getenv("DB_USER");
            if (dbUser == null || dbUser.isBlank()) dbUser = dotenv.get("DB_USER");
            if (dbUser == null || dbUser.isBlank()) dbUser = "postgres";

            String dbPassword = System.getenv("DB_PASSWORD");
            if (dbPassword == null || dbPassword.isBlank()) dbPassword = dotenv.get("DB_PASSWORD");
            if (dbPassword == null || dbPassword.isBlank()) dbPassword = "your_password_here";

            // Accept the connection string exactly as Neon shows it (postgresql://user:password@host/db?sslmode=require).
            if (dbUrl.startsWith("postgres://") || dbUrl.startsWith("postgresql://")) {
                java.net.URI uri = java.net.URI.create(dbUrl);
                if (uri.getUserInfo() != null) {
                    String[] info = uri.getUserInfo().split(":", 2);
                    dbUser = java.net.URLDecoder.decode(info[0], java.nio.charset.StandardCharsets.UTF_8);
                    if (info.length > 1) dbPassword = java.net.URLDecoder.decode(info[1], java.nio.charset.StandardCharsets.UTF_8);
                }
                StringBuilder jdbc = new StringBuilder("jdbc:postgresql://").append(uri.getHost());
                if (uri.getPort() > 0) jdbc.append(':').append(uri.getPort());
                jdbc.append(uri.getPath());
                if (uri.getQuery() != null) {
                    String kept = java.util.Arrays.stream(uri.getQuery().split("&"))
                            .filter(p -> !p.startsWith("channel_binding"))
                            .collect(java.util.stream.Collectors.joining("&"));
                    if (!kept.isEmpty()) jdbc.append('?').append(kept);
                }
                dbUrl = jdbc.toString();
            }


            HikariConfig config = new HikariConfig();
            config.setJdbcUrl(dbUrl);
            config.setDriverClassName("org.postgresql.Driver");
            config.setUsername(dbUser);
            config.setPassword(dbPassword);
            config.setMaximumPoolSize(3);
            config.setMinimumIdle(1);
            config.setIdleTimeout(30000);
            config.setConnectionTimeout(20000);
            config.setMaxLifetime(240000);

            dataSource = new HikariDataSource(config);
            initializeResellerSchema();
            System.out.println("? [CONNECTION MOAT ACTIVE] -> HikariCP data pool successfully anchored to port 5432!");

        } catch (Exception e) {
            System.err.println("? [CRITICAL DATABASE EMBARGO] -> Connection pool failure: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private static void initializeResellerSchema() {
        String sql = """
                CREATE TABLE IF NOT EXISTS reseller_accounts (
                    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                    email VARCHAR(255) NOT NULL UNIQUE,
                    password_hash VARCHAR(255) NOT NULL,
                    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    account_status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
                    CONSTRAINT valid_account_status
                        CHECK (account_status IN ('ACTIVE', 'SUSPENDED', 'DISABLED'))
                )
                """;

        try (Connection connection = dataSource.getConnection();
             var statement = connection.createStatement()) {
            statement.execute(sql);
            statement.execute("ALTER TABLE reseller_accounts ADD COLUMN IF NOT EXISTS store_name VARCHAR(120)");
            statement.execute("ALTER TABLE reseller_accounts ADD COLUMN IF NOT EXISTS store_slug VARCHAR(80)");
            statement.execute("CREATE UNIQUE INDEX IF NOT EXISTS idx_reseller_accounts_store_slug "
                    + "ON reseller_accounts (store_slug) WHERE store_slug IS NOT NULL");
        } catch (Exception e) {
            System.err.println("[RESELLER SCHEMA INITIALIZATION FAILED] " + e.getMessage());
        }
    }

    public static Connection getConnection() throws java.sql.SQLException {
        if (dataSource == null) {
            throw new java.sql.SQLException("Database connection source pool is offline.");
        }
        return dataSource.getConnection();
    }

    public static void main(String[] args) {
        System.out.println("======================================================================");
        System.out.println("?? TESTING PHYSICAL HARDWARE TRACKS: BOOTING DATABASE ENGINE...");
        System.out.println("======================================================================");
        try (Connection connection = getConnection();
             var statement = connection.createStatement()) {

            try (ResultSet result = statement.executeQuery("SELECT current_database(), version();")) {
                if (result.next()) {
                    System.out.println("Database: " + result.getString(1));
                    System.out.println("Server: " + result.getString(2));
                }
            }

            try (ResultSet result = statement.executeQuery("""
                    SELECT table_name
                    FROM information_schema.tables
                    WHERE table_schema = 'public'
                      AND table_name = 'reseller_accounts'
                    """)) {
                System.out.println("reseller_accounts exists: " + result.next());
            }

            try (ResultSet result = statement.executeQuery("""
                    SELECT column_name, data_type, is_nullable
                    FROM information_schema.columns
                    WHERE table_schema = 'public'
                      AND table_name = 'reseller_accounts'
                    ORDER BY ordinal_position
                    """)) {
                System.out.println("reseller_accounts columns:");
                boolean found = false;
                while (result.next()) {
                    found = true;
                    System.out.println("  " + result.getString("column_name") + " "
                            + result.getString("data_type") + " "
                            + ("NO".equals(result.getString("is_nullable")) ? "NOT NULL" : "NULLABLE"));
                }
                if (!found) {
                    System.out.println("  (none)");
                }
            }
        } catch (Exception e) {
            System.err.println("[DATABASE CHECK FAILED] " + e.getMessage());
        }
        System.out.println("======================================================================");
    }
}