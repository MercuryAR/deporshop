package com.deporshop.security;

import com.deporshop.repository.UsuarioRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * El token queda atado a la cuenta que lo emitió, no solo al email: una cuenta
 * nueva con el mismo email (por ejemplo tras un redeploy que vacía la base)
 * no puede usarse con un token viejo.
 */
@SpringBootTest
@AutoConfigureMockMvc
class TokenCuentaIntegrationTest {

    private static final String PASSWORD = "secret123";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Value("${jwt.secret}")
    private String jwtSecret;

    private static String emailUnico() {
        return "token-" + UUID.randomUUID() + "@example.com";
    }

    private String registrar(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("nombre", "Ana", "email", email, "password", PASSWORD))))
            .andExpect(status().isCreated())
            .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("token").asText();
    }

    private String tokenFirmado(String email, Map<String, Object> claims) {
        Date ahora = new Date();
        return Jwts.builder()
            .subject(email)
            .claims(claims)
            .issuedAt(ahora)
            .expiration(new Date(ahora.getTime() + 60_000))
            .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(jwtSecret)))
            .compact();
    }

    @Test
    void tokenDeUnaCuentaBorradaYVueltaARegistrar_devuelve401() throws Exception {
        String email = emailUnico();
        String tokenViejo = registrar(email);

        usuarioRepository.delete(usuarioRepository.findByEmail(email).orElseThrow());
        String tokenNuevo = registrar(email);

        mockMvc.perform(get("/api/pedidos/mis-pedidos").header("Authorization", "Bearer " + tokenViejo))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/pedidos/mis-pedidos").header("Authorization", "Bearer " + tokenNuevo))
            .andExpect(status().isOk());
    }

    @Test
    void tokenFirmadoSinElClaimDeCuenta_devuelve401() throws Exception {
        String email = emailUnico();
        registrar(email);

        String sinClaim = tokenFirmado(email, Map.of());

        mockMvc.perform(get("/api/pedidos/mis-pedidos").header("Authorization", "Bearer " + sinClaim))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenFirmadoConUnClaimDeCuentaQueNoCoincide_devuelve401() throws Exception {
        String email = emailUnico();
        registrar(email);

        String otroId = tokenFirmado(email, Map.of("uid", UUID.randomUUID().toString()));

        mockMvc.perform(get("/api/pedidos/mis-pedidos").header("Authorization", "Bearer " + otroId))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenDeOtraCuenta_conElEmailDeLaVictima_devuelve401() throws Exception {
        String atacante = emailUnico();
        String victima = emailUnico();
        String tokenAtacante = registrar(atacante);
        registrar(victima);

        // Reutiliza el claim de cuenta válido del atacante, pero con el email de otra persona.
        String uidAtacante = Jwts.parser()
            .verifyWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(jwtSecret))).build()
            .parseSignedClaims(tokenAtacante).getPayload().get("uid", String.class);
        String mezclado = tokenFirmado(victima, Map.of("uid", String.valueOf(uidAtacante)));

        mockMvc.perform(get("/api/pedidos/mis-pedidos").header("Authorization", "Bearer " + mezclado))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenInvalido_noRompeLasRutasPublicas() throws Exception {
        mockMvc.perform(get("/api/productos").header("Authorization", "Bearer no-es-un-jwt"))
            .andExpect(status().isOk());
        mockMvc.perform(post("/api/carrito/agregar").param("productoId", "1")
                .header("Authorization", "Bearer " + tokenFirmado(emailUnico(), Map.of())))
            .andExpect(status().isOk());
    }

    @Test
    void sinToken_lasRutasProtegidasSiguenRespondiendo403() throws Exception {
        mockMvc.perform(get("/api/pedidos/mis-pedidos")).andExpect(status().isForbidden());
    }

    @Test
    void flujoNormal_registroLoginYPedido() throws Exception {
        String email = emailUnico();
        registrar(email);

        MvcResult login = mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
            .andExpect(status().isOk())
            .andReturn();
        String token = objectMapper.readTree(login.getResponse().getContentAsString()).get("token").asText();

        mockMvc.perform(post("/api/pedidos")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("items", List.of(Map.of("productoId", 1, "cantidad", 1))))))
            .andExpect(status().isCreated());

        mockMvc.perform(get("/api/pedidos/mis-pedidos").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(1)))
            .andExpect(jsonPath("$[0].usuario.email").value(email));
    }
}
