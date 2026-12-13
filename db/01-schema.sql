-- Lesson 1.4: the products table.
-- Run:  mysql -h 127.0.0.1 -u cache_lab -pcache_lab_local cache_lab < ~/Desktop/cache-lab/db/01-schema.sql
-- (or open it in MySQL Workbench with the cache_lab schema selected and press ⚡)

CREATE TABLE IF NOT EXISTS products (
    id          BIGINT        NOT NULL AUTO_INCREMENT,
    name        VARCHAR(200)  NOT NULL,
    category    VARCHAR(50)   NOT NULL,
    price       DECIMAL(10,2) NOT NULL,          -- DECIMAL, never FLOAT/DOUBLE, for money
    stock       INT           NOT NULL,
    description VARCHAR(1000) NOT NULL,
    -- MySQL owns these two columns: it fills them in, the Java code never sets them.
    created_at  TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_products_category (category)         -- for the category listing in phase 2
) ENGINE = InnoDB;
