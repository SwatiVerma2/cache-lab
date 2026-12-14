package com.cachelab.store.catalog.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/**
 * Body of PUT /api/v1/products/{productId}/price, e.g. {"price": 4999.00}.
 * The rules match the column: price DECIMAL(10,2) → at most 8 digits before the point and 2 after.
 */
public record UpdatePriceRequest(
        @NotNull(message = "Price is required")
        @DecimalMin(value = "0.01", message = "Price must be at least 0.01")
        @Digits(integer = 8, fraction = 2, message = "Price can have at most 8 digits before the point and 2 after")
        BigDecimal price) {
}
