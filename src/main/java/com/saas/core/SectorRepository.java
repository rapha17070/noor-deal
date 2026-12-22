package com.saas.core;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Collection;

public class SectorRepository {

    private static void ensureTableExists(Connection conn) throws SQLException {
        String createTableSql = """
            CREATE TABLE IF NOT EXISTS sector_trend_history (
                id SERIAL PRIMARY KEY,
                product_sku VARCHAR(100) NOT NULL,
                country_code VARCHAR(10) NOT NULL,
                native_query VARCHAR(255),
                signals_count INT,
                intent_hits INT,
                overload_hits INT,
                longtail_hits INT,
                velocity_density NUMERIC(5, 2),
                saturation_index NUMERIC(5, 2),
                longtail_ratio NUMERIC(5, 2),
                noi_score NUMERIC(6, 2),
                status VARCHAR(100),
                discovered_pain_points TEXT,
                desired_features TEXT,
                use_cases TEXT,
                recorded_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
            );
        """;
        try (Statement stmt = conn.createStatement()) {
            stmt.execute(createTableSql);
            // Ensure new columns exist if table was already created previously
            stmt.execute("ALTER TABLE sector_trend_history ADD COLUMN IF NOT EXISTS discovered_pain_points TEXT;");
            stmt.execute("ALTER TABLE sector_trend_history ADD COLUMN IF NOT EXISTS desired_features TEXT;");
            stmt.execute("ALTER TABLE sector_trend_history ADD COLUMN IF NOT EXISTS use_cases TEXT;");
        }
    }

    public static void saveBatchSnapshots(Collection<ModernBulkProcessor.SectorReport> reports) {
        String sql = "INSERT INTO sector_trend_history (product_sku, country_code, native_query, signals_count, intent_hits, overload_hits, longtail_hits, velocity_density, saturation_index, longtail_ratio, noi_score, status, discovered_pain_points, desired_features, use_cases) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        
        try (Connection conn = DatabaseManager.getConnection()) {
            // Auto-provision table if missing
            ensureTableExists(conn);

            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                conn.setAutoCommit(false);
                for (ModernBulkProcessor.SectorReport r : reports) {
                    pstmt.setString(1, r.product());
                    pstmt.setString(2, r.cc());
                    pstmt.setString(3, r.query());
                    pstmt.setInt(4, r.signals());
                    pstmt.setInt(5, r.intentHits());
                    pstmt.setInt(6, r.overloadHits());
                    pstmt.setInt(7, r.longTailHits());
                    pstmt.setDouble(8, r.velocity());
                    pstmt.setDouble(9, r.saturation());
                    pstmt.setDouble(10, r.longTailRatio());
                    pstmt.setDouble(11, r.noi());
                    pstmt.setString(12, r.status());
                    pstmt.setString(13, String.join(" | ", r.painPoints()));
                    pstmt.setString(14, String.join(" | ", r.features()));
                    pstmt.setString(15, String.join(" | ", r.useCases()));
                    pstmt.addBatch();
                }
                pstmt.executeBatch();
                conn.commit();
                System.out.println("  [DB SUCCESS] Batch saved " + reports.size() + " sector trend snapshots successfully.");
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            System.err.println("  [DB ERROR] Batch save failed: " + e.getMessage());
        }
    }
}

