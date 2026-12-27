#!/usr/bin/env bash
# Lesson 1.10: how full is Redis, how many keys were evicted, and which products survived?
# Read-only: it changes nothing in Redis.
# Usage:  cd ~/Desktop/cache-lab/load && ./check-lru.sh
set -euo pipefail

DB=1   # the project's Redis drawer

# How many of the product ids from $1 to $2 are cached right now (EXISTS counts the keys that exist).
count_cached() {
    local keys=()
    for id in $(seq "$1" "$2"); do keys+=("store:product:v1:$id"); done
    redis-cli -n "$DB" EXISTS "${keys[@]}"
}

info_field() {   # $1 = INFO section, $2 = field name
    redis-cli INFO "$1" | grep "^$2:" | cut -d: -f2 | tr -d '\r'
}

echo "Memory limit (maxmemory):           $(info_field memory maxmemory_human)"
echo "Eviction policy:                    $(info_field memory maxmemory_policy)"
echo "Memory used now:                    $(info_field memory used_memory_human)"
echo "Keys evicted so far (evicted_keys): $(info_field stats evicted_keys)"
echo "Keys in drawer $DB:                    $(redis-cli -n "$DB" DBSIZE)"
echo
echo "Popular products   1..1000 still cached:     $(count_cached 1 1000) / 1000"
echo "Unpopular products 50001..51000 still cached: $(count_cached 50001 51000) / 1000"
