package com.deporshop.service;

import com.deporshop.exception.CantidadInvalidaException;

/** Reglas de cantidad compartidas por el carrito y los pedidos. */
public final class CantidadPermitida {

    /** Tope de unidades de un mismo producto, en el carrito y en un pedido. */
    public static final int MAXIMO_POR_PRODUCTO = 99;

    public static final String MENSAJE_RANGO =
        "La cantidad tiene que ser un número entero entre 1 y " + MAXIMO_POR_PRODUCTO + ".";

    private CantidadPermitida() {
    }

    public static void validar(int cantidad) {
        if (cantidad < 1 || cantidad > MAXIMO_POR_PRODUCTO) {
            throw new CantidadInvalidaException(MENSAJE_RANGO);
        }
    }

    public static String mensajeSinStock(String nombre, int disponibles) {
        if (disponibles <= 0) {
            return "«" + nombre + "» está sin stock.";
        }
        return "No hay stock suficiente de «" + nombre + "»: "
            + (disponibles == 1 ? "queda 1 unidad." : "quedan " + disponibles + " unidades.");
    }
}
