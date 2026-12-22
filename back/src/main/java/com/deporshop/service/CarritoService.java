package com.deporshop.service;

import com.deporshop.exception.RecursoNoEncontradoException;
import com.deporshop.exception.StockInsuficienteException;
import com.deporshop.model.CarritoItem;
import com.deporshop.model.Producto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.context.annotation.SessionScope;

import java.util.*;

/**
 * Carrito en la sesión HTTP. Valida la cantidad (entera, de 1 a {@link CantidadPermitida#MAXIMO_POR_PRODUCTO})
 * y que lo acumulado no supere el stock del producto en ese momento. Es un control para el usuario:
 * el carrito no reserva stock; el que manda es el pedido, que vuelve a validarlo y lo descuenta.
 */
@Service
@SessionScope
public class CarritoService {

    @Autowired
    private ProductoService productoService;

    private Map<Long, CarritoItem> carrito = new HashMap<>();

    public void agregarProducto(Long productoId, int cantidad) {
        CantidadPermitida.validar(cantidad);
        Producto producto = buscarProducto(productoId);

        CarritoItem existente = carrito.get(productoId);
        int enCarrito = existente == null ? 0 : existente.cantidad;
        validarDisponible(producto, enCarrito + cantidad, enCarrito);

        if (existente != null) {
            existente.actualizar(enCarrito + cantidad);
        } else {
            carrito.put(productoId, new CarritoItem(producto, cantidad));
        }
    }

    public void eliminarProducto(Long productoId) {
        carrito.remove(productoId);
    }

    /**
     * Cantidad 0 quita el producto (comportamiento previo de la API, que se mantiene).
     * Negativa o mayor al tope responde 400. El stock solo se valida al subir (409): bajar
     * siempre se permite, aunque siga por encima del stock, para que el usuario pueda
     * acomodar el carrito; el pedido igual lo frena. Si el producto no está en el carrito
     * no hace nada, como antes.
     */
    public void actualizarCantidad(Long productoId, int cantidad) {
        if (cantidad == 0) {
            carrito.remove(productoId);
            return;
        }
        CantidadPermitida.validar(cantidad);

        CarritoItem item = carrito.get(productoId);
        if (item == null) {
            return;
        }
        if (cantidad > item.cantidad) {
            validarDisponible(buscarProducto(productoId), cantidad, 0);
        }
        item.actualizar(cantidad);
    }

    private Producto buscarProducto(Long productoId) {
        return productoService.obtenerPorId(productoId)
            .orElseThrow(() -> new RecursoNoEncontradoException("Producto no encontrado"));
    }

    private void validarDisponible(Producto producto, int cantidadTotal, int yaEnCarrito) {
        if (cantidadTotal > producto.stock) {
            String mensaje = CantidadPermitida.mensajeSinStock(producto.nombre, producto.stock);
            if (yaEnCarrito > 0 && producto.stock > 0) {
                mensaje = mensaje.substring(0, mensaje.length() - 1) + " y ya tenés "
                    + yaEnCarrito + " en el carrito.";
            }
            throw new StockInsuficienteException(mensaje);
        }
        if (cantidadTotal > CantidadPermitida.MAXIMO_POR_PRODUCTO) {
            throw new StockInsuficienteException("Podés llevar hasta " + CantidadPermitida.MAXIMO_POR_PRODUCTO
                + " unidades de un mismo producto y ya tenés " + yaEnCarrito + " en el carrito.");
        }
    }

    /** Devuelve los ítems con el stock actual de cada producto, para que el front marque los que lo superan. */
    public List<CarritoItem> obtenerCarrito() {
        for (CarritoItem item : carrito.values()) {
            item.stockDisponible = productoService.obtenerPorId(item.productoId)
                .map(producto -> producto.stock)
                .orElse(0);
        }
        return new ArrayList<>(carrito.values());
    }

    public double obtenerTotal() {
        return carrito.values().stream()
            .mapToDouble(item -> item.subtotal)
            .sum();
    }

    public int obtenerCantidadTotal() {
        return carrito.values().stream()
            .mapToInt(item -> item.cantidad)
            .sum();
    }

    public void limpiarCarrito() {
        carrito.clear();
    }

    public boolean estaVacio() {
        return carrito.isEmpty();
    }
}
