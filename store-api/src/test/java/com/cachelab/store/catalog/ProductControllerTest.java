package com.cachelab.store.catalog;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Starts the whole app against the cache_lab_test database (seeded with db/02-seed-products.sql)
 * and calls the endpoint like a real client would.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProductControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void returnsProductWhenItExists() throws Exception {
        mockMvc.perform(get("/api/v1/products/42"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(42))
                .andExpect(jsonPath("$.data.name").value("Premium Phone #42"))
                .andExpect(jsonPath("$.data.category").value("phones"));
    }

    @Test
    void returns404WhenProductDoesNotExist() throws Exception {
        mockMvc.perform(get("/api/v1/products/999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.responseCode").value(404))
                .andExpect(jsonPath("$.errorMessage").value("Product not found: 999999"));
    }

    @Test
    void returns400WhenIdIsNotANumber() throws Exception {
        mockMvc.perform(get("/api/v1/products/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.responseCode").value(400));
    }
}
