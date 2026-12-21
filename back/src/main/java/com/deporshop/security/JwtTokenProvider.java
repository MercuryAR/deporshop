package com.deporshop.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.util.Date;

@Component
public class JwtTokenProvider {

    @Value("${jwt.secret}")
    private String jwtSecret;

    @Value("${jwt.expiration-ms}")
    private long jwtExpirationMs;

    private SecretKey getSigningKey() {
        // jwt.secret is expected to be a Base64-encoded string of at least 256 bits.
        byte[] keyBytes = Decoders.BASE64.decode(jwtSecret);
        return Keys.hmacShaKeyFor(keyBytes);
    }

    /** Claim con el identificador aleatorio de la cuenta (Usuario.uid) que emitió el token. */
    public static final String CLAIM_CUENTA = "uid";

    public String generarToken(String email, String uidCuenta) {
        if (uidCuenta == null || uidCuenta.isBlank()) {
            throw new IllegalArgumentException("El token necesita el identificador de la cuenta");
        }
        Date ahora = new Date();
        Date expiracion = new Date(ahora.getTime() + jwtExpirationMs);

        return Jwts.builder()
            .subject(email)
            .claim(CLAIM_CUENTA, uidCuenta)
            .issuedAt(ahora)
            .expiration(expiracion)
            .signWith(getSigningKey())
            .compact();
    }

    public String obtenerEmailDeToken(String token) {
        Claims claims = Jwts.parser()
            .verifyWith(getSigningKey())
            .build()
            .parseSignedClaims(token)
            .getPayload();
        return claims.getSubject();
    }

    /** Claims de un token con firma y vencimiento válidos, o null si el token no sirve. */
    public Claims leerClaims(String token) {
        try {
            return Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
        } catch (JwtException | IllegalArgumentException e) {
            return null;
        }
    }

    public boolean validarToken(String token) {
        try {
            Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token);
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }
}
