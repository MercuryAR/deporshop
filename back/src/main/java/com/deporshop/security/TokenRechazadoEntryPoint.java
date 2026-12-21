package com.deporshop.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.authentication.Http403ForbiddenEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Respuesta para una ruta protegida sin autenticación válida.
 * Si el request trajo un token que no se aceptó (firma, vencimiento o cuenta), responde 401
 * con el mismo formato de error que el resto de la API. Sin token mantiene el 403 de siempre.
 */
@Component
public class TokenRechazadoEntryPoint implements AuthenticationEntryPoint {

    private final AuthenticationEntryPoint sinToken = new Http403ForbiddenEntryPoint();
    private final ObjectMapper objectMapper;

    public TokenRechazadoEntryPoint(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException, ServletException {
        if (request.getAttribute(JwtAuthenticationFilter.ATRIBUTO_TOKEN_RECHAZADO) == null) {
            sinToken.commence(request, response, authException);
            return;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", HttpStatus.UNAUTHORIZED.value());
        body.put("error", "La sesión no es válida. Iniciá sesión de nuevo.");
        body.put("timestamp", LocalDateTime.now().toString());

        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\"");
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
