-- Lesson 1.4: fill the products table with 100,000 sample products.
-- Run:  mysql -h 127.0.0.1 -u cache_lab -pcache_lab_local cache_lab < ~/Desktop/cache-lab/db/02-seed-products.sql
-- Safe to run again: it empties the table first, so you always end up with exactly 100,000 rows.

-- A recursive query may repeat itself only 1,000 times by default; we need 100,000.
SET SESSION cte_max_recursion_depth = 100000;

TRUNCATE TABLE products;

INSERT INTO products (name, category, price, stock, description)
WITH RECURSIVE seq (n) AS (
    SELECT 1
    UNION ALL
    SELECT n + 1 FROM seq WHERE n < 100000          -- generates the numbers 1 .. 100000
)
SELECT
    -- e.g. "Wireless Headphones #3"
    CONCAT(ELT(1 + FLOOR(n / 8) % 8, 'Running', 'Classic', 'Smart', 'Wireless',
                                     'Organic', 'Premium', 'Compact', 'Travel'),
           ' ',
           ELT(1 + n % 8, 'Shoes', 'Watch', 'Phone', 'Headphones',
                          'Tea', 'Backpack', 'Camera', 'Bottle'),
           ' #', n),
    ELT(1 + n % 8, 'footwear', 'watches', 'phones', 'audio',
                   'grocery', 'bags', 'cameras', 'home'),
    ROUND(99 + MOD(n * 7919, 99000) / 10, 2),         -- a price between 99.00 and ~9999.00
    MOD(n * 31, 500),                                 -- stock between 0 and 499
    CONCAT('Sample product ', n, '. ', REPEAT('Lightweight, durable and great value. ', 8))
FROM seq;

SELECT COUNT(*) AS products_loaded FROM products;
