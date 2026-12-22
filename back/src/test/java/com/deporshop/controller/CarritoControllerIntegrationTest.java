package com.deporshop.controller;

import com.deporshop.model.Categoria;
import com.deporshop.model.Producto;
import com.deporshop.repository.CategoriaRepository;
import com.deporshop.repository.ProductoRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

import java.util.ArrayList;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Carrito en sesión: cantidades válidas y tope por stock. Cada test crea su propio producto
 * y lo borra al terminar, para no alterar el catálogo de ejemplo que verifican otros tests.
 */
@SpringBootTest
@AutoConfigureMockMvc
class CarritoControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProductoRepository productoRepository;

    @Autowired
    private CategoriaRepository categoriaRepository;

    private final List<Long> creados = new ArrayList<>();
    private final MockHttpSession sesion = new MockHttpSession();

    private Long productoConStock(int stock) {
        Categoria categoria = categoriaRepository.findAll().get(0);
        Producto producto = new Producto("Producto de prueba", "Solo para tests", 1000, categoria);
        producto.stock = stock;
        Long id = productoRepository.save(producto).id;
        creados.add(id);
        return id;
    }

    @AfterEach
    void borrarProductosDePrueba() {
        productoRepository.deleteAllById(creados);
    }

    private org.springframework.test.web.servlet.ResultActions agregar(Long productoId, String cantidad) throws Exception {
        return mockMvc.perform(post("/api/carrito/agregar").session(sesion)
            .param("productoId", String.valueOf(productoId)).param("cantidad", cantidad));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "-5", "0", "abc", "1.5", "100", "1000000", "99999999999"})
    void agregar_conCantidadInvalida_devuelve400YNoTocaElCarrito(String cantidad) throws Exception {
        Long id = productoConStock(500);

        agregar(id, cantidad)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.error").value("La cantidad tiene que ser un número entero entre 1 y 99."));

        mockMvc.perform(get("/api/carrito").session(sesion))
            .andExpect(jsonPath("$.items", hasSize(0)));
    }

    @Test
    void agregar_sinProductoId_devuelve400() throws Exception {
        mockMvc.perform(post("/api/carrito/agregar").session(sesion).param("cantidad", "1"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("Falta el parámetro 'productoId'."));
    }

    @Test
    void agregar_productoInexistente_devuelve404() throws Exception {
        agregar(999999L, "1").andExpect(status().isNotFound());
    }

    @Test
    void agregar_dentroDelStock_devuelve200() throws Exception {
        Long id = productoConStock(3);

        agregar(id, "2").andExpect(status().isOk()).andExpect(jsonPath("$.cantidad").value(2));
        agregar(id, "1").andExpect(status().isOk()).andExpect(jsonPath("$.items[0].cantidad").value(3));
    }

    @Test
    void agregar_porEncimaDelStock_devuelve409() throws Exception {
        Long id = productoConStock(3);

        agregar(id, "4")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.status").value(409))
            .andExpect(jsonPath("$.error").value("No hay stock suficiente de «Producto de prueba»: quedan 3 unidades."));
    }

    @Test
    void agregar_acumuladoPorEncimaDelStock_devuelve409YConservaLoQueHabia() throws Exception {
        Long id = productoConStock(3);
        agregar(id, "2").andExpect(status().isOk());

        agregar(id, "2")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value(containsString("ya tenés 2 en el carrito")));

        mockMvc.perform(get("/api/carrito").session(sesion))
            .andExpect(jsonPath("$.items[0].cantidad").value(2));
    }

    @Test
    void agregar_productoSinStock_devuelve409() throws Exception {
        Long id = productoConStock(0);

        agregar(id, "1")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value("«Producto de prueba» está sin stock."));
    }

    @Test
    void agregar_acumuladoPorEncimaDelTope_devuelve409() throws Exception {
        Long id = productoConStock(500);
        agregar(id, "99").andExpect(status().isOk());

        agregar(id, "1")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value(containsString("hasta 99 unidades")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "abc", "100"})
    void actualizar_conCantidadInvalida_devuelve400(String cantidad) throws Exception {
        Long id = productoConStock(10);
        agregar(id, "2").andExpect(status().isOk());

        mockMvc.perform(put("/api/carrito/actualizar/" + id).session(sesion).param("cantidad", cantidad))
            .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/carrito").session(sesion))
            .andExpect(jsonPath("$.items[0].cantidad").value(2));
    }

    @Test
    void actualizar_aCero_quitaElProducto() throws Exception {
        Long id = productoConStock(10);
        agregar(id, "2").andExpect(status().isOk());

        mockMvc.perform(put("/api/carrito/actualizar/" + id).session(sesion).param("cantidad", "0"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items", hasSize(0)));
    }

    @Test
    void actualizar_bajarConStockMenorAlCarrito_sePermiteYMarcaElStockDisponible() throws Exception {
        Long id = productoConStock(10);
        agregar(id, "10").andExpect(status().isOk());
        Producto producto = productoRepository.findById(id).orElseThrow();
        producto.stock = 3;
        productoRepository.save(producto);

        mockMvc.perform(put("/api/carrito/actualizar/" + id).session(sesion).param("cantidad", "9"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].cantidad").value(9))
            .andExpect(jsonPath("$.items[0].stockDisponible").value(3));

        // Subir sigue validando contra el stock actual.
        mockMvc.perform(put("/api/carrito/actualizar/" + id).session(sesion).param("cantidad", "10"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value("No hay stock suficiente de «Producto de prueba»: quedan 3 unidades."));
        mockMvc.perform(put("/api/carrito/actualizar/" + id).session(sesion).param("cantidad", "3"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].cantidad").value(3));
    }

    @Test
    void actualizar_porEncimaDelStock_devuelve409() throws Exception {
        Long id = productoConStock(3);
        agregar(id, "1").andExpect(status().isOk());

        mockMvc.perform(put("/api/carrito/actualizar/" + id).session(sesion).param("cantidad", "4"))
            .andExpect(status().isConflict());
        mockMvc.perform(put("/api/carrito/actualizar/" + id).session(sesion).param("cantidad", "3"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].cantidad").value(3));
    }
}
