package com.deporshop.config;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class SecurityConfigIntegrationTest {

    private static final String CUERPO = "{\"nombre\":\"Cambiado\",\"precio\":1,\"stock\":1}";

    @Autowired
    private MockMvc mockMvc;

    private String tokenDeUnaCuentaNueva() throws Exception {
        String cuerpo = "{\"nombre\":\"Cliente\",\"email\":\"cliente-" + UUID.randomUUID()
            + "@test.com\",\"password\":\"secret123\"}";
        String respuesta = mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON).content(cuerpo))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return JsonPath.read(respuesta, "$.token");
    }

    @ParameterizedTest
    @CsvSource({
        "POST,/api/productos", "PUT,/api/productos/1", "PATCH,/api/productos/1", "DELETE,/api/productos/6",
        "POST,/api/categorias", "PUT,/api/categorias/1", "DELETE,/api/categorias/1"
    })
    void escribirEnElCatalogo_quedaCerradoConYSinLogin(String metodo, String ruta) throws Exception {
        mockMvc.perform(request(HttpMethod.valueOf(metodo), ruta)
                .contentType(MediaType.APPLICATION_JSON).content(CUERPO))
            .andExpect(status().isForbidden());

        mockMvc.perform(request(HttpMethod.valueOf(metodo), ruta)
                .header("Authorization", "Bearer " + tokenDeUnaCuentaNueva())
                .contentType(MediaType.APPLICATION_JSON).content(CUERPO))
            .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/productos")).andExpect(jsonPath("$.length()").value(6))
            .andExpect(jsonPath("$[?(@.nombre == 'Cambiado')]").isEmpty());
        mockMvc.perform(get("/api/categorias")).andExpect(jsonPath("$.length()").value(3));
    }

    @ParameterizedTest
    @CsvSource({"/api/productos", "/api/productos/1", "/api/productos/buscar/short", "/api/categorias", "/api/categorias/1", "/api/carrito"})
    void leerElCatalogoYElCarrito_siguePublico(String ruta) throws Exception {
        mockMvc.perform(get(ruta)).andExpect(status().isOk());
        mockMvc.perform(head(ruta)).andExpect(status().isOk());
    }

    @Test
    void agregarAlCarrito_siguePublico() throws Exception {
        mockMvc.perform(post("/api/carrito/agregar").param("productoId", "1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.cantidad").value(1));
    }

    @Test
    void consolaH2_cerradaPorDefecto() throws Exception {
        mockMvc.perform(get("/h2-console/")).andExpect(status().isForbidden());
    }
}
