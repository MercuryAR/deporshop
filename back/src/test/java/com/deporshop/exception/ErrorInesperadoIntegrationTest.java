package com.deporshop.exception;

import com.deporshop.service.ProductoService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Un error que no es del dominio responde 500 con un mensaje genérico: ni el SQL, ni nombres
 * de clases, ni el texto de la excepción llegan al cliente.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ErrorInesperadoIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProductoService productoService;

    @Test
    void errorDeBase_devuelve500GenericoSinDetalles() throws Exception {
        when(productoService.obtenerTodos()).thenThrow(new DataIntegrityViolationException(
            "could not execute statement [select * from productos p where p.secreto=?] com.deporshop.model.Producto"));

        mockMvc.perform(get("/api/productos"))
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.status").value(500))
            .andExpect(jsonPath("$.error").value(GlobalExceptionHandler.MENSAJE_ERROR_INESPERADO))
            .andExpect(jsonPath("$.timestamp").isString())
            .andExpect(content().string(not(containsString("select"))))
            .andExpect(content().string(not(containsString("com.deporshop"))))
            .andExpect(content().string(not(containsString("secreto"))));
    }

    @Test
    void runtimeExceptionCualquiera_devuelve500YNo404() throws Exception {
        when(productoService.obtenerPorId(any())).thenThrow(new IllegalStateException("detalle interno"));

        mockMvc.perform(get("/api/productos/1"))
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.error").value(GlobalExceptionHandler.MENSAJE_ERROR_INESPERADO))
            .andExpect(content().string(not(containsString("detalle interno"))));
    }
}
