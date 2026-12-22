package com.deporshop;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

/**
 * La autenticación es solo por JWT ({@code JwtAuthenticationFilter}). Se excluye el usuario en memoria
 * que Spring Boot crea por defecto: la API no lo usa y su contraseña generada quedaba impresa en el log.
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class DeporShopApplication {
    public static void main(String[] args) {
        SpringApplication.run(DeporShopApplication.class, args);
    }
}
