package com.letsplay.product;

import com.letsplay.config.SecurityConfig;
import com.letsplay.exception.GlobalExceptionHandler;
import com.letsplay.exception.NotFoundException;
import com.letsplay.product.dto.ProductResponse;
import com.letsplay.security.CustomUserDetailsService;
import com.letsplay.security.JwtAuthFilter;
import com.letsplay.security.JwtService;
import com.letsplay.user.User;
import com.letsplay.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ProductController.class)
@Import({SecurityConfig.class, JwtAuthFilter.class, JwtService.class, GlobalExceptionHandler.class})
class ProductControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProductService productService;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private CustomUserDetailsService customUserDetailsService;

    @Test
    void list_withoutAuth_returnsOk() throws Exception {
        when(productService.listAll())
                .thenReturn(List.of(new ProductResponse("p1", "Ball", "Size 5", 29.99, "u1")));

        mockMvc.perform(get("/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("p1"))
                .andExpect(jsonPath("$[0].name").value("Ball"));
    }

    @Test
    void get_withoutAuth_returnsProduct() throws Exception {
        when(productService.get("p1"))
                .thenReturn(new ProductResponse("p1", "Ball", "Size 5", 29.99, "u1"));

        mockMvc.perform(get("/products/p1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("p1"))
                .andExpect(jsonPath("$.name").value("Ball"));
    }

    @Test
    void get_missingProduct_returns404() throws Exception {
        when(productService.get("missing")).thenThrow(new NotFoundException("Product not found"));

        mockMvc.perform(get("/products/missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }
}
