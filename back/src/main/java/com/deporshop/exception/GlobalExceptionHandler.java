package com.deporshop.exception;

import com.deporshop.service.CantidadPermitida;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Traduce las excepciones a respuestas {@code {status, error, timestamp}}. Los mensajes son para el
 * usuario: nunca repiten valores que mandó el cliente ni detalles internos (clases, SQL, trazas).
 * Lo inesperado responde 500 con un mensaje genérico y se registra completo solo en el log del servidor.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    static final String MENSAJE_ERROR_INESPERADO = "Ocurrió un error inesperado. Intentá de nuevo.";
    static final String MENSAJE_NO_EXISTE = "El recurso solicitado no existe.";
    static final String MENSAJE_METODO_NO_PERMITIDO = "El método no está permitido en esta ruta.";
    static final String MENSAJE_TIPO_NO_SOPORTADO = "El tipo de contenido no es compatible. Enviá los datos como application/json.";
    static final String MENSAJE_SOLICITUD_INVALIDA = "La solicitud no es válida.";

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidationException(MethodArgumentNotValidException ex) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            fieldErrors.put(error.getField(), error.getDefaultMessage());
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", HttpStatus.BAD_REQUEST.value());
        body.put("error", "Error de validación");
        body.put("timestamp", LocalDateTime.now().toString());
        body.put("fieldErrors", fieldErrors);

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    @ExceptionHandler(EmailYaRegistradoException.class)
    public ResponseEntity<Map<String, Object>> handleEmailYaRegistrado(EmailYaRegistradoException ex) {
        return buildResponse(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(CredencialesInvalidasException.class)
    public ResponseEntity<Map<String, Object>> handleCredencialesInvalidas(CredencialesInvalidasException ex) {
        return buildResponse(HttpStatus.UNAUTHORIZED, ex.getMessage());
    }

    @ExceptionHandler(DemasiadosIntentosException.class)
    public ResponseEntity<Map<String, Object>> handleDemasiadosIntentos(DemasiadosIntentosException ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("status", HttpStatus.TOO_MANY_REQUESTS.value());
        body.put("error", DemasiadosIntentosException.MENSAJE);
        body.put("timestamp", LocalDateTime.now().toString());
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
            .header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getSegundosEspera()))
            .body(body);
    }

    @ExceptionHandler(RecursoNoEncontradoException.class)
    public ResponseEntity<Map<String, Object>> handleNotFound(RecursoNoEncontradoException ex) {
        return buildResponse(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    /** El mensaje de Hibernate nombra la clase de la entidad: no se reenvía al cliente. */
    @ExceptionHandler(EntityNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleEntidadNoEncontrada(EntityNotFoundException ex) {
        return buildResponse(HttpStatus.NOT_FOUND, MENSAJE_NO_EXISTE);
    }

    /** Ruta inexistente (con permiso para llegar a Spring MVC; sin token las rutas protegidas siguen en 403). */
    @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
    public ResponseEntity<Map<String, Object>> handleRutaInexistente(Exception ex) {
        return buildResponse(HttpStatus.NOT_FOUND, MENSAJE_NO_EXISTE);
    }

    /** Ruta existente con otro método (por ejemplo GET a /api/carrito/agregar): 405 con la cabecera Allow. */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<Map<String, Object>> handleMetodoNoPermitido(HttpRequestMethodNotSupportedException ex) {
        return buildResponse(HttpStatus.METHOD_NOT_ALLOWED, ex.getHeaders(), MENSAJE_METODO_NO_PERMITIDO);
    }

    /** Cuerpo con un Content-Type que el endpoint no acepta: 415 con la cabecera Accept. No repite el tipo recibido. */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<Map<String, Object>> handleTipoNoSoportado(HttpMediaTypeNotSupportedException ex) {
        return buildResponse(HttpStatus.UNSUPPORTED_MEDIA_TYPE, ex.getHeaders(), MENSAJE_TIPO_NO_SOPORTADO);
    }

    @ExceptionHandler(CarritoVacioException.class)
    public ResponseEntity<Map<String, Object>> handleCarritoVacio(CarritoVacioException ex) {
        return buildResponse(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(CantidadInvalidaException.class)
    public ResponseEntity<Map<String, Object>> handleCantidadInvalida(CantidadInvalidaException ex) {
        return buildResponse(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(StockInsuficienteException.class)
    public ResponseEntity<Map<String, Object>> handleStockInsuficiente(StockInsuficienteException ex) {
        return buildResponse(HttpStatus.CONFLICT, ex.getMessage());
    }

    /** Un lock que no se obtuvo a tiempo entre pedidos simultáneos: no se descontó nada, se puede reintentar. */
    @ExceptionHandler(ConcurrencyFailureException.class)
    public ResponseEntity<Map<String, Object>> handleConcurrencia(ConcurrencyFailureException ex) {
        return buildResponse(HttpStatus.CONFLICT,
            "Hay muchos pedidos al mismo tiempo y no se pudo confirmar el tuyo. Intentá de nuevo.");
    }

    /** Parámetro con tipo inválido (por ejemplo cantidad=abc o un número que no entra en un entero). No repite el valor recibido. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Map<String, Object>> handleTipoInvalido(MethodArgumentTypeMismatchException ex) {
        String mensaje = "cantidad".equals(ex.getName())
            ? CantidadPermitida.MENSAJE_RANGO
            : "El valor de '" + ex.getName() + "' no es válido.";
        return buildResponse(HttpStatus.BAD_REQUEST, mensaje);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<Map<String, Object>> handleParametroFaltante(MissingServletRequestParameterException ex) {
        return buildResponse(HttpStatus.BAD_REQUEST, "Falta el parámetro '" + ex.getParameterName() + "'.");
    }

    /** JSON mal formado o con tipos que no corresponden (cantidad con texto, decimales o fuera de rango de entero). */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> handleCuerpoInvalido(HttpMessageNotReadableException ex) {
        return buildResponse(HttpStatus.BAD_REQUEST,
            "Los datos enviados no tienen un formato válido (por ejemplo, una cantidad que no es un número entero).");
    }

    @ExceptionHandler(AccesoNoAutorizadoException.class)
    public ResponseEntity<Map<String, Object>> handleAccesoNoAutorizado(AccesoNoAutorizadoException ex) {
        return buildResponse(HttpStatus.FORBIDDEN, ex.getMessage());
    }

    /**
     * Todo lo demás. Las excepciones estándar de Spring MVC que traen su propio código 4xx
     * (por ejemplo 406 o un encabezado obligatorio que falta) conservan ese código con un mensaje
     * genérico. El resto es un error del servidor: 500 sin detalles y la excepción completa en el log.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleGenericException(Exception ex) {
        if (ex instanceof ErrorResponse errorResponse && errorResponse.getStatusCode().is4xxClientError()) {
            HttpStatusCode status = errorResponse.getStatusCode();
            log.debug("Solicitud rechazada con {}: {}", status.value(), ex.getClass().getSimpleName());
            return buildResponse(status, errorResponse.getHeaders(), MENSAJE_SOLICITUD_INVALIDA);
        }
        log.error("Error inesperado al procesar la solicitud", ex);
        return buildResponse(HttpStatus.INTERNAL_SERVER_ERROR, MENSAJE_ERROR_INESPERADO);
    }

    private ResponseEntity<Map<String, Object>> buildResponse(HttpStatusCode status, String message) {
        return buildResponse(status, HttpHeaders.EMPTY, message);
    }

    private ResponseEntity<Map<String, Object>> buildResponse(HttpStatusCode status, HttpHeaders headers, String message) {
        Map<String, Object> body = new HashMap<>();
        body.put("status", status.value());
        body.put("error", message);
        body.put("timestamp", LocalDateTime.now().toString());
        return ResponseEntity.status(status).headers(headers).body(body);
    }
}
