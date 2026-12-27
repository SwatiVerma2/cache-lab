package com.cachelab.store.catalog.repository;

import com.cachelab.store.catalog.entity.Product;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;

/**
 * Spring Data writes findById, save, count ... for us at startup.
 */
@Repository
public interface ProductRepository extends JpaRepository<Product, Long> {

    /**
     * Lesson 1.8: change ONLY the price column. Returns how many rows matched (0 = no such product).
     * A targeted UPDATE instead of "load, change, save()": save() writes every column back,
     * so it could overwrite a stock change someone else made in between.
     * Must run inside a transaction: the service provides it.
     */
    @Modifying
    @Query("UPDATE Product p SET p.price = :price WHERE p.id = :productId")
    int updatePrice(@Param("productId") Long productId, @Param("price") BigDecimal price);

    /**
     * Lesson 2.1: only the ids on one page of a category. MySQL answers from the category index alone
     * ("Using index"): no product rows are read. Pageable adds LIMIT/OFFSET; no extra COUNT query.
     */
    @Query("SELECT p.id FROM Product p WHERE p.category = :category ORDER BY p.id")
    List<Long> findIdsByCategory(@Param("category") String category, Pageable pageable);
}
