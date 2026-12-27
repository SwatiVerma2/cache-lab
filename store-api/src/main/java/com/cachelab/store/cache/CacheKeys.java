package com.cachelab.store.cache;

/**
 * The ONLY place that builds Redis key names, so every reader and writer uses exactly the same key.
 * Pattern: app : entity : version : id   e.g. store:product:v1:42
 */
public final class CacheKeys {

    private static final String APP = "store";
    private static final String SEPARATOR = ":";

    /** Bump to v2 if the cached JSON shape changes: new code reads v2, old v1 keys just expire. */
    private static final String PRODUCT_VERSION = "v1";

    private CacheKeys() {
        throw new UnsupportedOperationException("Utility class");
    }

    public static String product(Long productId) {
        return String.join(SEPARATOR, APP, "product", PRODUCT_VERSION, String.valueOf(productId));
    }

    /** Lesson 4.2: the lock that lets only one request load this product from MySQL, e.g. store:lock:product:v1:42 */
    public static String productLock(Long productId) {
        return String.join(SEPARATOR, APP, "lock", "product", PRODUCT_VERSION, String.valueOf(productId));
    }
}
