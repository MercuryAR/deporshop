package com.deporshop.service;

import com.deporshop.exception.CredencialesInvalidasException;
import com.deporshop.exception.EmailYaRegistradoException;
import com.deporshop.model.Usuario;
import com.deporshop.repository.UsuarioRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UsuarioServiceTest {

    @Mock
    private UsuarioRepository usuarioRepository;

    @InjectMocks
    private UsuarioService usuarioService;

    @Test
    void registrar_conEmailNuevo_hasheaLaPasswordYGuarda() {
        when(usuarioRepository.existsByEmail("juan@example.com")).thenReturn(false);
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));

        Usuario resultado = usuarioService.registrar("Juan", "juan@example.com", "secret123");

        assertThat(resultado.nombre).isEqualTo("Juan");
        assertThat(resultado.email).isEqualTo("juan@example.com");
        assertThat(resultado.password).isNotEqualTo("secret123"); // nunca se guarda en texto plano
        assertThat(new BCryptPasswordEncoder().matches("secret123", resultado.password)).isTrue();
    }

    @Test
    void registrar_conEmailYaRegistrado_lanzaExcepcion() {
        when(usuarioRepository.existsByEmail("juan@example.com")).thenReturn(true);

        assertThatThrownBy(() -> usuarioService.registrar("Juan", "juan@example.com", "secret123"))
            .isInstanceOf(EmailYaRegistradoException.class);
    }

    @Test
    void autenticar_conCredencialesCorrectas_devuelveElUsuario() {
        Usuario usuario = new Usuario();
        usuario.email = "juan@example.com";
        usuario.password = new BCryptPasswordEncoder().encode("secret123");
        when(usuarioRepository.findByEmail("juan@example.com")).thenReturn(Optional.of(usuario));

        Usuario resultado = usuarioService.autenticar("juan@example.com", "secret123");

        assertThat(resultado).isEqualTo(usuario);
    }

    @Test
    void autenticar_conPasswordIncorrecta_lanzaCredencialesInvalidas() {
        Usuario usuario = new Usuario();
        usuario.email = "juan@example.com";
        usuario.password = new BCryptPasswordEncoder().encode("secret123");
        when(usuarioRepository.findByEmail("juan@example.com")).thenReturn(Optional.of(usuario));

        assertThatThrownBy(() -> usuarioService.autenticar("juan@example.com", "wrong-password"))
            .isInstanceOf(CredencialesInvalidasException.class);
    }

    @Test
    void autenticar_conEmailInexistente_lanzaCredencialesInvalidas() {
        when(usuarioRepository.findByEmail("nadie@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> usuarioService.autenticar("nadie@example.com", "cualquiera"))
            .isInstanceOf(CredencialesInvalidasException.class);
    }

    @Test
    void autenticar_conEmailInexistente_igualComparaConBcrypt() {
        // En Spring Security 7 BCryptPasswordEncoder.matches(...) es final y no se puede espiar con
        // Mockito: se registra la comparación en matchesNonNull, que es lo que matches(...) delega.
        List<String[]> comparaciones = new ArrayList<>();
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder() {
            @Override
            protected boolean matchesNonNull(String rawPassword, String encodedPassword) {
                comparaciones.add(new String[] { rawPassword, encodedPassword });
                return super.matchesNonNull(rawPassword, encodedPassword);
            }
        };
        ReflectionTestUtils.setField(usuarioService, "passwordEncoder", encoder);
        when(usuarioRepository.findByEmail("nadie@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> usuarioService.autenticar("nadie@example.com", "cualquiera"))
            .isInstanceOf(CredencialesInvalidasException.class);

        // Con un email inexistente se paga el mismo costo de bcrypt que con uno real.
        assertThat(comparaciones).singleElement().satisfies(c -> {
            assertThat(c[0]).isEqualTo("cualquiera");
            assertThat(c[1]).startsWith("$2a$");
        });
    }
}
