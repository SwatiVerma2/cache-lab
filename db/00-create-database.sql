-- Lesson 1.2: a separate database and user for the cache-lab project.
-- Run once as root:   mysql -u root -p < ~/Desktop/cache-lab/db/00-create-database.sql
--
-- Why a separate database?  So nothing we do here (seeding 100k rows, load tests)
-- can touch your OrderService data.
-- Why a separate user?      The app gets access to cache_lab only, not to every database.
-- The password is for this local learning project only.

CREATE DATABASE IF NOT EXISTS cache_lab      CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE IF NOT EXISTS cache_lab_test CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE USER IF NOT EXISTS 'cache_lab'@'localhost' IDENTIFIED BY 'cache_lab_local';

GRANT ALL PRIVILEGES ON cache_lab.*      TO 'cache_lab'@'localhost';
GRANT ALL PRIVILEGES ON cache_lab_test.* TO 'cache_lab'@'localhost';

-- Lets us read the global "Questions" counter (how many queries MySQL has run)
-- to measure how much load the cache takes off the database.
GRANT PROCESS ON *.* TO 'cache_lab'@'localhost';

FLUSH PRIVILEGES;
