package com.deporshop.security;

import com.deporshop.model.Usuario;
import com.deporshop.repository.UsuarioRepository;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.Objects;
import java.util.Optional;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String HEADER_NAME = "Authorization";
    private static final String TOKEN_PREFIX = "Bearer ";

    /** Marca el request cuando trajo un token que no se aceptó, para responder 401 en vez de 403. */
    public static final String ATRIBUTO_TOKEN_RECHAZADO = JwtAuthenticationFilter.class.getName() + ".tokenRechazado";

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                     @NonNull HttpServletResponse response,
                                     @NonNull FilterChain filterChain) throws ServletException, IOException {
        String token = obtenerTokenDeRequest(request);

        if (token != null) {
            Optional<String> email = emailDeCuentaVigente(token);
            if (email.isPresent()) {
                UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(email.get(), null, Collections.emptyList());
                authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));

                SecurityContextHolder.getContext().setAuthentication(authentication);
            } else {
                // Las rutas públicas siguen funcionando como anónimo; las protegidas responden 401.
                request.setAttribute(ATRIBUTO_TOKEN_RECHAZADO, Boolean.TRUE);
            }
        }

        filterChain.doFilter(request, response);
    }

    /**
     * El token vale solo si su firma y vencimiento son válidos y si la cuenta que lo emitió
     * (claim uid) sigue existiendo con el mismo email. Una cuenta nueva con el mismo email
     * tiene otro uid, así que un token anterior no sirve para ella.
     */
    private Optional<String> emailDeCuentaVigente(String token) {
        Claims claims = jwtTokenProvider.leerClaims(token);
        if (claims == null || claims.getSubject() == null) {
            return Optional.empty();
        }
        String uid;
        try {
            uid = claims.get(JwtTokenProvider.CLAIM_CUENTA, String.class);
        } catch (JwtException e) {
            return Optional.empty();
        }
        if (uid == null || uid.isBlank()) {
            return Optional.empty();
        }
        return usuarioRepository.findByUid(uid)
            .map((Usuario usuario) -> usuario.email)
            .filter(email -> Objects.equals(email, claims.getSubject()));
    }

    private String obtenerTokenDeRequest(HttpServletRequest request) {
        String header = request.getHeader(HEADER_NAME);
        if (header != null && header.startsWith(TOKEN_PREFIX)) {
            return header.substring(TOKEN_PREFIX.length());
        }
        return null;
    }
}
