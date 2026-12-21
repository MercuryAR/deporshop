package com.deporshop.exception;

/**
 * Se superó el límite de intentos de login o registro. El mensaje es siempre el mismo,
 * para no revelar si el email existe.
 */
public class DemasiadosIntentosException extends RuntimeException {

    public static final String MENSAJE = "Demasiados intentos. Esperá unos minutos y volvé a intentar.";

    private final long segundosEspera;

    public DemasiadosIntentosException(long segundosEspera) {
        super(MENSAJE);
        this.segundosEspera = segundosEspera;
    }

    public long getSegundosEspera() {
        return segundosEspera;
    }
}
