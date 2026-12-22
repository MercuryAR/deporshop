package com.deporshop.controller;

import com.deporshop.model.Categoria;
import com.deporshop.model.Producto;
import com.deporshop.repository.CategoriaRepository;
import com.deporshop.repository.ProductoRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Pedidos contra el stock: se descuenta todo o nada en la misma transacción y dos pedidos
 * simultáneos no venden la misma unidad. Cada test usa productos propios que borra al terminar.
 */
@SpringBootTest
@AutoConfigureMockMvc
class StockPedidosIntegrationTest {

    private static final double PRECIO = 1000;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ProductoRepository productoRepository;

    @Autowired
    private CategoriaRepository categoriaRepository;

    private final List<Long> creados = new ArrayList<>();

    private Long productoConStock(String nombre, int stock) {
        Categoria categoria = categoriaRepository.findAll().get(0);
        Producto producto = new Producto(nombre, "Solo para tests", PRECIO, categoria);
        producto.stock = stock;
        Long id = productoRepository.save(producto).id;
        creados.add(id);
        return id;
    }

    private int stock(Long id) {
        return productoRepository.findById(id).orElseThrow().stock;
    }

    @AfterEach
    void borrarProductosDePrueba() {
        productoRepository.deleteAllById(creados);
    }

    private String token() throws Exception {
        String cuerpo = objectMapper.writeValueAsString(Map.of(
            "nombre", "Comprador", "email", "stock-" + UUID.randomUUID() + "@example.com", "password", "secret123"));
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON).content(cuerpo))
            .andExpect(status().isCreated())
            .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("token").asText();
    }

    private ResultActions pedir(String token, String cuerpoJson) throws Exception {
        return mockMvc.perform(post("/api/pedidos")
            .header("Authorization", "Bearer " + token)
            .contentType(MediaType.APPLICATION_JSON)
            .content(cuerpoJson));
    }

    private ResultActions pedir(String token, List<Map<String, Object>> items) throws Exception {
        return pedir(token, objectMapper.writeValueAsString(Map.of("items", items)));
    }

    private static Map<String, Object> item(Long productoId, Object cantidad) {
        return Map.of("productoId", productoId, "cantidad", cantidad);
    }

    @Test
    void pedidoConStockSuficiente_devuelve201YDescuentaElStock() throws Exception {
        Long id = productoConStock("Pelota", 5);

        pedir(token(), List.of(item(id, 3)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.items[0].cantidad").value(3))
            .andExpect(jsonPath("$.total").value(3 * PRECIO));

        assertThat(stock(id)).isEqualTo(2);
    }

    @Test
    void pedidoPorTodoElStock_loDejaEnCeroYElSiguienteEsRechazado() throws Exception {
        Long id = productoConStock("Pelota", 2);
        String token = token();

        pedir(token, List.of(item(id, 2))).andExpect(status().isCreated());
        assertThat(stock(id)).isZero();

        pedir(token, List.of(item(id, 1)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value("«Pelota» está sin stock."));
        assertThat(stock(id)).isZero();
    }

    @Test
    void pedidoQueExcedeElStock_devuelve409YNoDescuentaNada() throws Exception {
        Long id = productoConStock("Pelota", 2);

        pedir(token(), List.of(item(id, 3)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.status").value(409))
            .andExpect(jsonPath("$.error").value("No hay stock suficiente de «Pelota»: quedan 2 unidades."));

        assertThat(stock(id)).isEqualTo(2);
    }

    @Test
    void pedidoConVariosItemsDondeUnoNoAlcanza_noDescuentaNingunoYNoSeGuarda() throws Exception {
        // El primero (id menor) se descuenta antes de detectar que el segundo no alcanza: el rollback lo repone.
        Long alcanza = productoConStock("Remera", 10);
        Long noAlcanza = productoConStock("Gorra", 1);
        String token = token();

        pedir(token, List.of(item(alcanza, 4), item(noAlcanza, 2)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value("No hay stock suficiente de «Gorra»: queda 1 unidad."));

        assertThat(stock(alcanza)).isEqualTo(10);
        assertThat(stock(noAlcanza)).isEqualTo(1);
        mockMvc.perform(get("/api/pedidos/mis-pedidos").header("Authorization", "Bearer " + token))
            .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void itemsRepetidosDelMismoProducto_seSumanYSeValidanContraElStock() throws Exception {
        Long id = productoConStock("Medias", 5);
        String token = token();

        pedir(token, List.of(item(id, 2), item(id, 3)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.items", hasSize(1)))
            .andExpect(jsonPath("$.items[0].cantidad").value(5))
            .andExpect(jsonPath("$.total").value(5 * PRECIO));
        assertThat(stock(id)).isZero();

        Long otro = productoConStock("Medias largas", 4);
        pedir(token, List.of(item(otro, 3), item(otro, 2))).andExpect(status().isConflict());
        assertThat(stock(otro)).isEqualTo(4);
    }

    @Test
    void itemsRepetidosQueSuperanElTope_devuelve400() throws Exception {
        Long id = productoConStock("Medias", 500);

        pedir(token(), List.of(item(id, 60), item(id, 60)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("Podés pedir hasta 99 unidades de «Medias»."));
        assertThat(stock(id)).isEqualTo(500);
    }

    @Test
    void productoInexistente_devuelve404YNoDescuentaLosDemas() throws Exception {
        Long id = productoConStock("Pelota", 5);

        pedir(token(), List.of(item(id, 1), item(999999L, 1)))
            .andExpect(status().isNotFound());
        assertThat(stock(id)).isEqualTo(5);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, 100, 1000000})
    void cantidadFueraDeRango_devuelve400ConElDetalle(int cantidad) throws Exception {
        Long id = productoConStock("Pelota", 5);

        pedir(token(), List.of(item(id, cantidad)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.fieldErrors['items[0].cantidad']")
                .value("La cantidad tiene que ser un número entero entre 1 y 99."));
        assertThat(stock(id)).isEqualTo(5);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"abc\"", "\"2\"", "1.5", "99999999999", "null"})
    void cantidadNoEntera_devuelve400(String cantidadJson) throws Exception {
        Long id = productoConStock("Pelota", 5);

        pedir(token(), "{\"items\":[{\"productoId\":" + id + ",\"cantidad\":" + cantidadJson + "}]}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400));
        assertThat(stock(id)).isEqualTo(5);
    }

    @Test
    void precioYTotalEnviadosPorElCliente_seIgnoran() throws Exception {
        Long id = productoConStock("Pelota", 5);

        String cuerpo = "{\"total\":1,\"items\":[{\"productoId\":" + id
            + ",\"cantidad\":2,\"precio\":1,\"subtotal\":2,\"nombre\":\"Otra cosa\"}]}";
        pedir(token(), cuerpo)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.items[0].precio").value(PRECIO))
            .andExpect(jsonPath("$.items[0].subtotal").value(2 * PRECIO))
            .andExpect(jsonPath("$.items[0].nombre").value("Pelota"))
            .andExpect(jsonPath("$.total").value(2 * PRECIO));
    }

    @Test
    void pedidosSimultaneosPorLaUltimaUnidad_soloUnoLoLogra() throws Exception {
        assertSoloVendeLoQueHay(1, 8);
    }

    @Test
    void pedidosSimultaneosPorPocasUnidades_noVendenDeMas() throws Exception {
        assertSoloVendeLoQueHay(3, 10);
    }

    private void assertSoloVendeLoQueHay(int stockInicial, int compradores) throws Exception {
        Long id = productoConStock("Última unidad", stockInicial);
        List<String> tokens = new ArrayList<>();
        for (int i = 0; i < compradores; i++) {
            tokens.add(token());
        }
        String cuerpo = objectMapper.writeValueAsString(Map.of("items", List.of(item(id, 1))));

        CountDownLatch largada = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(compradores);
        try {
            List<Future<Integer>> resultados = new ArrayList<>();
            for (String token : tokens) {
                Callable<Integer> compra = () -> {
                    largada.await();
                    return pedir(token, cuerpo).andReturn().getResponse().getStatus();
                };
                resultados.add(pool.submit(compra));
            }
            largada.countDown();

            int creados = 0;
            int rechazados = 0;
            for (Future<Integer> resultado : resultados) {
                int estado = resultado.get(30, TimeUnit.SECONDS);
                if (estado == 201) {
                    creados++;
                } else if (estado == 409) {
                    rechazados++;
                }
            }
            assertThat(creados).isEqualTo(stockInicial);
            assertThat(rechazados).isEqualTo(compradores - stockInicial);
            assertThat(stock(id)).isZero();
        } finally {
            pool.shutdownNow();
        }
    }
}
