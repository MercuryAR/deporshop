package com.deporshop.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * Resuelve la IP del cliente para el límite de intentos.
 *
 * Por defecto usa la dirección de la conexión (getRemoteAddr) y no lee cabeceras:
 * X-Forwarded-For la puede mandar cualquier cliente, y el proxy de Render la extiende
 * en vez de reemplazarla. Solo si se configura app.auth.limite.ip-cabecera se toma
 * la IP de esa cabecera, que tiene que ser una que el proxy de adelante siempre
 * sobrescriba. Si la cabecera es X-Forwarded-For se usa el último valor, el que
 * agregó el proxy más cercano.
 */
@Component
public class IpCliente {

    private static final Pattern IP = Pattern.compile("[0-9A-Fa-f:.]{2,45}");

    private final String cabecera;

    public IpCliente(@Value("${app.auth.limite.ip-cabecera:}") String cabecera) {
        this.cabecera = cabecera == null ? "" : cabecera.trim();
    }

    public String resolver(HttpServletRequest request) {
        if (!cabecera.isEmpty()) {
            String valor = request.getHeader(cabecera);
            if (valor != null) {
                String candidato = valor;
                if ("X-Forwarded-For".equalsIgnoreCase(cabecera)) {
                    int coma = valor.lastIndexOf(',');
                    candidato = coma >= 0 ? valor.substring(coma + 1) : valor;
                }
                candidato = candidato.trim();
                if (IP.matcher(candidato).matches()) {
                    return candidato;
                }
            }
        }
        return request.getRemoteAddr();
    }
}
