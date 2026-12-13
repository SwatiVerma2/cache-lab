package com.cachelab.store.catalog.repository;

import com.cachelab.store.catalog.entity.Product;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * No code needed: Spring Data writes findById, save, count ... for us at startup.
 */
@Repository
public interface ProductRepository extends JpaRepository<Product, Long> {
}
