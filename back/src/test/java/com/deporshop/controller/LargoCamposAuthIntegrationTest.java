package com.deporshop.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Largos máximos en registro y login: nombre y email hasta 255 caracteres (columnas de Usuario),
 * contraseña hasta 72 bytes en UTF-8 (límite de BCrypt). Antes, pasarse daba 500.
 */
@SpringBootTest
@AutoConfigureMockMvc
class LargoCamposAuthIntegrationTest {

    private static final String MENSAJE_PASSWORD =
        "La contraseña puede tener como máximo 72 caracteres (menos si usa acentos o símbolos)";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private String emailUnico() {
        return "largo-" + UUID.randomUUID() + "@example.com";
    }

    private ResultActions registrar(String nombre, String email, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/register")
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(Map.of("nombre", nombre, "email", email, "password", password))));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))));
    }

    @Test
    void passwordDe72Bytes_seRegistraYPermiteLogin() throws Exception {
        String email = emailUnico();
        String password = "p".repeat(72);
        registrar("Largo", email, password).andExpect(status().isCreated());
        login(email, password).andExpect(status().isOk());
    }

    @Test
    void passwordDeMasDe72Bytes_devuelve400ConMensajeSinRepetirLaClave() throws Exception {
        String password = "clave-secreta-" + "x".repeat(59); // 73 bytes
        registrar("Largo", emailUnico(), password)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.fieldErrors.password").value(MENSAJE_PASSWORD))
            .andExpect(content().string(not(containsString("clave-secreta"))));
    }

    @Test
    void passwordConAcentos_cuentaBytesNoCaracteres() throws Exception {
        // 37 caracteres, 74 bytes en UTF-8.
        registrar("Largo", emailUnico(), "ñ".repeat(37))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.fieldErrors.password").value(MENSAJE_PASSWORD));
        // 36 caracteres, 72 bytes.
        registrar("Largo", emailUnico(), "ñ".repeat(36)).andExpect(status().isCreated());
    }

    @Test
    void nombreDe255Caracteres_seAcepta_yDe256Devuelve400() throws Exception {
        registrar("n".repeat(255), emailUnico(), "secret123").andExpect(status().isCreated());
        registrar("n".repeat(256), emailUnico(), "secret123")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.fieldErrors.nombre").value("El nombre puede tener como máximo 255 caracteres"));
    }

    @Test
    void emailDeMasDe255Caracteres_devuelve400EnRegistroYLogin() throws Exception {
        // 60 + 1 + 4 * 61 + 3 = 308 caracteres, con partes que @Email acepta por separado.
        String email = "a".repeat(60) + "@" + "b".repeat(60) + "." + "c".repeat(60) + "." + "d".repeat(60) + "."
            + "e".repeat(60) + ".com";
        registrar("Largo", email, "secret123").andExpect(status().isBadRequest());
        login(email, "secret123").andExpect(status().isBadRequest());
    }

    @Test
    void loginConPasswordDeMasDe72Bytes_devuelve401ComoCualquierClaveIncorrecta() throws Exception {
        String email = emailUnico();
        registrar("Largo", email, "secret123").andExpect(status().isCreated());

        login(email, "z".repeat(200))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.error").value("Credenciales inválidas"));
        login(emailUnico(), "z".repeat(200))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.error").value("Credenciales inválidas"));
    }

    @Test
    void loginConPasswordLarga_cuentaParaElLimiteDeIntentos() throws Exception {
        String email = emailUnico();
        registrar("Largo", email, "secret123").andExpect(status().isCreated());
        for (int i = 0; i < 5; i++) {
            login(email, "z".repeat(100)).andExpect(status().isUnauthorized());
        }
        login(email, "secret123").andExpect(status().isTooManyRequests());
    }
}
