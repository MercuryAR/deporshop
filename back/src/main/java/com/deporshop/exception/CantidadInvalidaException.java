package com.deporshop.exception;

/** Cantidad fuera de rango en el carrito o en un pedido. Se responde con 400. */
public class CantidadInvalidaException extends RuntimeException {
    public CantidadInvalidaException(String message) {
        super(message);
    }
}
