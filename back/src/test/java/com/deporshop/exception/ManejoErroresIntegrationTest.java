package com.deporshop.exception;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Códigos de estado de los errores de Spring MVC (405, 415, ruta inexistente) y 404 de dominio,
 * con el formato {status, error, timestamp} y sin repetir lo que mandó el cliente.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ManejoErroresIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ApplicationContext context;

    private String token() throws Exception {
        Map<String, String> registro = Map.of("nombre", "Errores Test",
            "email", "errores-" + UUID.randomUUID() + "@example.com", "password", "secret123");
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(registro)))
            .andExpect(status().isCreated())
            .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("token").asString();
    }

    @Test
    void metodoNoPermitido_enRutaPublica_devuelve405ConAllow() throws Exception {
        mockMvc.perform(get("/api/carrito/agregar").param("productoId", "1"))
            .andExpect(status().isMethodNotAllowed())
            .andExpect(header().string(HttpHeaders.ALLOW, containsString("POST")))
            .andExpect(jsonPath("$.status").value(405))
            .andExpect(jsonPath("$.error").value(GlobalExceptionHandler.MENSAJE_METODO_NO_PERMITIDO))
            .andExpect(jsonPath("$.timestamp").isString());
    }

    @Test
    void metodoNoPermitido_enRutaProtegida_conToken405YSinToken403() throws Exception {
        mockMvc.perform(get("/api/pedidos").header("Authorization", "Bearer " + token()))
            .andExpect(status().isMethodNotAllowed())
            .andExpect(header().string(HttpHeaders.ALLOW, containsString("POST")))
            .andExpect(jsonPath("$.status").value(405));

        mockMvc.perform(get("/api/pedidos"))
            .andExpect(status().isForbidden());
    }

    @Test
    void tipoDeContenidoNoSoportado_devuelve415SinRepetirElTipo() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                .contentType("text/x-tipo-inventado")
                .content("email=a@b.com"))
            .andExpect(status().isUnsupportedMediaType())
            .andExpect(header().string(HttpHeaders.ACCEPT, containsString("application/json")))
            .andExpect(jsonPath("$.status").value(415))
            .andExpect(jsonPath("$.error").value(GlobalExceptionHandler.MENSAJE_TIPO_NO_SOPORTADO))
            .andExpect(content().string(not(containsString("tipo-inventado"))));
    }

    @Test
    void rutaInexistente_conAccesoAMvc_devuelve404SinRepetirLaRuta() throws Exception {
        mockMvc.perform(get("/api/productos/no/existe/ruta-inventada"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.status").value(404))
            .andExpect(jsonPath("$.error").value(GlobalExceptionHandler.MENSAJE_NO_EXISTE))
            .andExpect(content().string(not(containsString("ruta-inventada"))));

        mockMvc.perform(get("/api/ruta-inventada").header("Authorization", "Bearer " + token()))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.error").value(GlobalExceptionHandler.MENSAJE_NO_EXISTE));
    }

    @Test
    void rutaInexistente_sinToken_sigueSiendo403() throws Exception {
        mockMvc.perform(get("/api/ruta-inventada"))
            .andExpect(status().isForbidden());
    }

    @Test
    void recursosDeDominioInexistentes_siguenDevolviendo404() throws Exception {
        String token = token();
        mockMvc.perform(get("/api/pedidos/999999").header("Authorization", "Bearer " + token))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.error").value("Pedido no encontrado"));

        mockMvc.perform(post("/api/carrito/agregar").param("productoId", "999999").param("cantidad", "1"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.error").value("Producto no encontrado"));

        Map<String, Object> pedido = Map.of("items", List.of(Map.of("productoId", 987654, "cantidad", 1)));
        mockMvc.perform(post("/api/pedidos")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(pedido)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.error").value("Uno de los productos del pedido ya no existe."))
            .andExpect(content().string(not(containsString("987654"))));
    }

    /** Sin open-in-view, el pedido y su historial se arman con el usuario y los ítems ya cargados. */
    @Test
    void pedidoPropio_porIdYEnElHistorial_traeUsuarioEItems() throws Exception {
        String email = "propio-" + UUID.randomUUID() + "@example.com";
        Map<String, String> registro = Map.of("nombre", "Propio", "email", email, "password", "secret123");
        MvcResult registroResult = mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(registro)))
            .andExpect(status().isCreated())
            .andReturn();
        String token = objectMapper.readTree(registroResult.getResponse().getContentAsString()).get("token").asString();

        Map<String, Object> pedido = Map.of("items", List.of(Map.of("productoId", 1, "cantidad", 1)));
        MvcResult creado = mockMvc.perform(post("/api/pedidos")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(pedido)))
            .andExpect(status().isCreated())
            .andReturn();
        long id = objectMapper.readTree(creado.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(get("/api/pedidos/" + id).header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.usuario.email").value(email))
            .andExpect(jsonPath("$.items[0].productoId").value(1));

        mockMvc.perform(get("/api/pedidos/mis-pedidos").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].usuario.email").value(email))
            .andExpect(jsonPath("$[0].items[0].cantidad").value(1));
    }

    @Test
    void noHayUsuarioEnMemoriaConContrasenaGenerada() {
        assertThat(context.getBeansOfType(UserDetailsService.class)).isEmpty();
    }
}
