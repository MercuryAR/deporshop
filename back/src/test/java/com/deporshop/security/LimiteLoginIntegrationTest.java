package com.deporshop.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Límite de intentos en login y registro, con el contexto Spring real.
 * El límite por IP se activa solo para estos tests; cada test usa su propia IP
 * para que los contadores de uno no afecten a otro.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
    "app.auth.limite.por-ip=true",
    "app.auth.limite.max-fallos-email=5",
    "app.auth.limite.max-fallos-ip=8",
    "app.auth.limite.max-registros-ip=3"
})
class LimiteLoginIntegrationTest {

    private static final String PASSWORD = "secret123";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private static String emailUnico() {
        return "limite-" + UUID.randomUUID() + "@example.com";
    }

    private static String ipUnica() {
        UUID u = UUID.randomUUID();
        return "10." + (Math.abs(u.getMostSignificantBits()) % 250) + "."
            + (Math.abs(u.getLeastSignificantBits()) % 250) + "." + (1 + Math.abs(u.hashCode()) % 250);
    }

    private static RequestPostProcessor desde(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }

    private void registrar(String email, String ip) throws Exception {
        mockMvc.perform(post("/api/auth/register").with(desde(ip))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("nombre", "Ana", "email", email, "password", PASSWORD))))
            .andExpect(status().isCreated());
    }

    private ResultActions login(String email, String password, String ip) throws Exception {
        return mockMvc.perform(post("/api/auth/login").with(desde(ip))
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))));
    }

    @Test
    void trasCincoFallos_elLoginDevuelve429ConRetryAfter_inclusoConLaPasswordCorrecta() throws Exception {
        String ip = ipUnica();
        String email = emailUnico();
        registrar(email, ip);

        for (int i = 0; i < 5; i++) {
            login(email, "incorrecta", ip).andExpect(status().isUnauthorized());
        }

        MvcResult bloqueado = login(email, "incorrecta", ip)
            .andExpect(status().isTooManyRequests())
            .andExpect(header().exists("Retry-After"))
            .andExpect(jsonPath("$.status").value(429))
            .andExpect(jsonPath("$.error").isNotEmpty())
            .andReturn();
        long segundos = Long.parseLong(bloqueado.getResponse().getHeader("Retry-After"));
        assertThat(segundos).isBetween(1L, 15L * 60);

        login(email, PASSWORD, ip).andExpect(status().isTooManyRequests());
    }

    @Test
    void elBloqueoEsPorEmail_yNoAfectaAOtraCuenta() throws Exception {
        String ip = ipUnica();
        String bloqueado = emailUnico();
        String otro = emailUnico();
        registrar(bloqueado, ip);
        registrar(otro, ip);

        for (int i = 0; i < 5; i++) {
            login(bloqueado, "incorrecta", ip).andExpect(status().isUnauthorized());
        }
        login(bloqueado, PASSWORD, ip).andExpect(status().isTooManyRequests());

        login(otro, PASSWORD, ip).andExpect(status().isOk());
        // Desde otra IP el email sigue bloqueado: el contador es del email, no de la conexión.
        login(bloqueado, PASSWORD, ipUnica()).andExpect(status().isTooManyRequests());
    }

    @Test
    void elEmailSeNormaliza_mayusculasYEspaciosCuentanComoElMismo() throws Exception {
        String ip = ipUnica();
        String email = emailUnico();
        registrar(email, ip);

        for (int i = 0; i < 5; i++) {
            String variante = i % 2 == 0 ? email.toUpperCase() : email;
            login(variante, "incorrecta", ip).andExpect(status().isUnauthorized());
        }
        login(email, PASSWORD, ip).andExpect(status().isTooManyRequests());
    }

    @Test
    void elMensajeDeBloqueoEsElMismoExistaONoElEmail() throws Exception {
        String ip = ipUnica();
        String existente = emailUnico();
        String inexistente = emailUnico();
        registrar(existente, ip);

        for (int i = 0; i < 5; i++) {
            login(existente, "incorrecta", ip).andExpect(status().isUnauthorized());
        }
        String ip2 = ipUnica();
        for (int i = 0; i < 5; i++) {
            login(inexistente, "incorrecta", ip2).andExpect(status().isUnauthorized());
        }

        String errorExistente = objectMapper.readTree(login(existente, "x", ip).andExpect(status().isTooManyRequests())
            .andReturn().getResponse().getContentAsString()).get("error").asText();
        String errorInexistente = objectMapper.readTree(login(inexistente, "x", ip2).andExpect(status().isTooManyRequests())
            .andReturn().getResponse().getContentAsString()).get("error").asText();
        assertThat(errorExistente).isEqualTo(errorInexistente);
    }

    @Test
    void unLoginCorrecto_limpiaElContadorDelEmail() throws Exception {
        String ip = ipUnica();
        String email = emailUnico();
        registrar(email, ip);

        for (int i = 0; i < 4; i++) {
            login(email, "incorrecta", ip).andExpect(status().isUnauthorized());
        }
        login(email, PASSWORD, ip).andExpect(status().isOk());

        // Con el contador limpio vuelven a entrar cinco fallos antes del bloqueo.
        // Otra IP, para que el tope por IP de este test no se mezcle con el del email.
        String otraIp = ipUnica();
        for (int i = 0; i < 5; i++) {
            login(email, "incorrecta", otraIp).andExpect(status().isUnauthorized());
        }
        login(email, "incorrecta", otraIp).andExpect(status().isTooManyRequests());
    }

    @Test
    void porIp_bloqueaTrasElTopeAunqueCadaIntentoUseOtroEmail() throws Exception {
        String ip = ipUnica();
        for (int i = 0; i < 8; i++) {
            login(emailUnico(), "incorrecta", ip).andExpect(status().isUnauthorized());
        }
        String nuevo = emailUnico();
        login(nuevo, "incorrecta", ip).andExpect(status().isTooManyRequests());

        // Otra IP con el mismo email no está bloqueada.
        login(nuevo, "incorrecta", ipUnica()).andExpect(status().isUnauthorized());
    }

    @Test
    void porIp_unXForwardedForInventadoNoEsquivaElTope() throws Exception {
        String ip = ipUnica();
        for (int i = 0; i < 8; i++) {
            mockMvc.perform(post("/api/auth/login").with(desde(ip))
                    .header("X-Forwarded-For", "203.0.113." + i)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(Map.of("email", emailUnico(), "password", "x"))))
                .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(post("/api/auth/login").with(desde(ip))
                .header("X-Forwarded-For", "198.51.100.7")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", emailUnico(), "password", "x"))))
            .andExpect(status().isTooManyRequests());
    }

    @Test
    void registro_tieneTopePorIp() throws Exception {
        String ip = ipUnica();
        for (int i = 0; i < 3; i++) {
            registrar(emailUnico(), ip);
        }
        mockMvc.perform(post("/api/auth/register").with(desde(ip))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("nombre", "Ana", "email", emailUnico(), "password", PASSWORD))))
            .andExpect(status().isTooManyRequests())
            .andExpect(header().exists("Retry-After"));

        registrar(emailUnico(), ipUnica());
    }
}
