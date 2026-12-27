#!/usr/bin/env bash
# Runs a k6 script and measures how many queries MySQL handled during the test.
# Usage:  cd ~/Desktop/cache-lab/load && ./run.sh 01-product-page.js
set -euo pipefail
cd "$(dirname "$0")"

SCRIPT="${1:?Usage: ./run.sh <k6-script.js>}"
APP_URL="${BASE_URL:-http://localhost:8080}"

# Read one MySQL status counter (they only ever go up, so after - before = what happened during the test).
mysql_counter() {
    mysql -h 127.0.0.1 -u cache_lab -pcache_lab_local -N -B \
          -e "SHOW GLOBAL STATUS LIKE '$1'" 2>/dev/null | awk '{print $2}'
}

if ! curl -sf "$APP_URL/health" > /dev/null; then
    echo "The app is not running (or not healthy) at $APP_URL. Start it first: mvn spring-boot:run"
    exit 1
fi

# Lesson 1.11: start the app's hit/miss counters from zero, so they cover only this test.
curl -sf -X POST "$APP_URL/api/v1/admin/cache-stats/reset" > /dev/null

# Lesson 5.1: how many commands Redis handled (all drawers; only goes up, like the MySQL counters).
redis_commands() {
    redis-cli INFO stats | awk -F: '/^total_commands_processed:/ {print $2}' | tr -d '\r'
}

redis_before=$(redis_commands)
selects_before=$(mysql_counter Com_select)
questions_before=$(mysql_counter Questions)
start=$(date +%s)

k6 run "$SCRIPT"

end=$(date +%s)
selects=$(( $(mysql_counter Com_select) - selects_before ))
questions=$(( $(mysql_counter Questions) - questions_before ))
redis_cmds=$(( $(redis_commands) - redis_before ))
seconds=$(( end - start ))

echo
echo "================ MySQL during this test (${seconds}s) ================"
echo "SELECT queries      : ${selects}  (~$(( selects / seconds ))/s)"
echo "All statements      : ${questions}  (~$(( questions / seconds ))/s)  <- includes transaction housekeeping"

echo "================ Redis during this test ================"
echo "Redis commands      : ${redis_cmds}  (~$(( redis_cmds / seconds ))/s)"
echo "================ Cache during this test ================"
curl -sf "$APP_URL/api/v1/admin/cache-stats" | python3 -I -c '
import json, sys
s = json.load(sys.stdin)["data"]
print("Server memory hits {:,}  <- lesson 5.1: answered without asking Redis".format(s.get("localHits", 0)))
print("Redis hits {:,}   Misses {:,}   Hit ratio {}%  (both levels)".format(s["hits"], s["misses"], s["hitRatioPercent"]))
print("Loads from MySQL {:,}  <- lesson 4.2: actual MySQL reads to fill the cache".format(s.get("dbLoads", 0)))'
echo "Copy the numbers into ~/Desktop/cache-lab/docs/results.md"
