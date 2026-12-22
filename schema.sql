-- =====================================================================
-- AFFILIATE BOT / MARKET INTELLIGENCE DATABASE SCHEMA
-- =====================================================================

-- 1. Country Intelligence & Macro Targets (from MarketRanker)
CREATE TABLE IF NOT EXISTS target_countries (
    country_code VARCHAR(3) PRIMARY KEY,
    country_name VARCHAR(100) NOT NULL,
    gdp_per_capita NUMERIC(12, 2),
    competition_factor NUMERIC(4, 2),
    english_proficiency VARCHAR(20),
    efficiency_score NUMERIC(10, 4),
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- 2. Trade Evidence (UN Comtrade Macro Telemetry)
CREATE TABLE IF NOT EXISTS trade_evidence (
    id SERIAL PRIMARY KEY,
    reporter_code INT NOT NULL,
    country_code VARCHAR(3),
    period VARCHAR(10) NOT NULL,
    flow_code VARCHAR(10),
    cmd_code VARCHAR(20) NOT NULL,
    total_trade_value NUMERIC(16, 2),
    total_quantity NUMERIC(16, 2),
    active_partners INT,
    top_3_partner_share NUMERIC(5, 4),
    recorded_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- 3. Competition Evidence (Scrapling Retail Telemetry)
CREATE TABLE IF NOT EXISTS competition_evidence (
    id SERIAL PRIMARY KEY,
    store_name VARCHAR(100) NOT NULL,
    country_code VARCHAR(3) NOT NULL,
    product_query VARCHAR(255) NOT NULL,
    product_price NUMERIC(10, 2),
    stock_status VARCHAR(50),
    target_url TEXT NOT NULL,
    recorded_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- 4. Social & Community Intent Evidence (Reddit / Social Mentions)
CREATE TABLE IF NOT EXISTS social_evidence (
    id SERIAL PRIMARY KEY,
    platform VARCHAR(50) NOT NULL,
    keyword VARCHAR(255) NOT NULL,
    country_code VARCHAR(3),
    mention_count INT DEFAULT 0,
    buying_intent_score NUMERIC(5, 2), -- Measures "where to buy" sentiment
    recorded_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- 5. Final Demand Assessment & Opportunity Scores (Synthesized by DemandEngine)
CREATE TABLE IF NOT EXISTS demand_assessments (
    id SERIAL PRIMARY KEY,
    product_sku VARCHAR(100) NOT NULL,
    country_code VARCHAR(3) NOT NULL,
    city_name VARCHAR(100),
    trade_score NUMERIC(5, 2),
    competition_score NUMERIC(5, 2),
    social_score NUMERIC(5, 2),
    final_demand_score NUMERIC(5, 2) NOT NULL, -- 0 to 100
    opportunity_verdict VARCHAR(50) NOT NULL, -- e.g. "HIGH_PRIORITY", "WATCHLIST", "IGNORE"
    calculated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- Indexes for blazing fast querying across HikariCP
CREATE INDEX IF NOT EXISTS idx_demand_product_country ON demand_assessments(product_sku, country_code);
CREATE INDEX IF NOT EXISTS idx_competition_product ON competition_evidence(product_query, country_code);

-- 6. Sector Trend History (Longitudinal tracking for ModernBulkProcessor)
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
    recorded_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_trend_history_product_country ON sector_trend_history(product_sku, country_code, recorded_at);

