package com.deporshop.exception;

/**
 * La cantidad pedida supera el stock disponible (o el tope por producto sumando lo que ya
 * hay en el carrito). Depende del estado del catálogo, no del request: se responde con 409.
 */
public class StockInsuficienteException extends RuntimeException {
    public StockInsuficienteException(String message) {
        super(message);
    }
}
