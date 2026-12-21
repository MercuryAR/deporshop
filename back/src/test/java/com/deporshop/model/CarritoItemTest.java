package com.deporshop.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CarritoItemTest {

    @Test
    void copiaLaImagenDelProducto() {
        Producto producto = new Producto("Short deportivo", "Short ligero", 27999, new Categoria("Ropa Deportiva"));
        producto.imagenUrl = "/img/short-deportivo.jpg";

        CarritoItem item = new CarritoItem(producto, 2);

        assertEquals("/img/short-deportivo.jpg", item.imagenUrl);
        assertEquals(2, item.cantidad);
    }
}
