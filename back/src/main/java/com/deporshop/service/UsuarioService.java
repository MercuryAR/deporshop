package com.deporshop.service;

import com.deporshop.exception.CredencialesInvalidasException;
import com.deporshop.exception.EmailYaRegistradoException;
import com.deporshop.model.Usuario;
import com.deporshop.repository.UsuarioRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

@Service
public class UsuarioService {

    @Autowired
    private UsuarioRepository usuarioRepository;

    private BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    /**
     * Hash de una contraseña al azar que nadie conoce. Si el email no existe se compara contra
     * este hash, así el login tarda lo mismo que con una cuenta real y el tiempo de respuesta
     * no revela qué emails están registrados.
     */
    private final String hashFicticio = new BCryptPasswordEncoder().encode(UUID.randomUUID().toString());

    public Usuario registrar(String nombre, String email, String rawPassword) {
        if (usuarioRepository.existsByEmail(email)) {
            throw new EmailYaRegistradoException("El email ya está registrado");
        }
        Usuario usuario = new Usuario();
        usuario.nombre = nombre;
        usuario.email = email;
        usuario.password = passwordEncoder.encode(rawPassword);
        usuario.uid = UUID.randomUUID().toString();
        return usuarioRepository.save(usuario);
    }

    public Optional<Usuario> buscarPorEmail(String email) {
        return usuarioRepository.findByEmail(email);
    }

    public Usuario autenticar(String email, String rawPassword) {
        Optional<Usuario> usuario = usuarioRepository.findByEmail(email);
        String hash = usuario.map(u -> u.password).orElse(hashFicticio);
        boolean coincide = passwordEncoder.matches(rawPassword, hash);
        if (usuario.isEmpty() || !coincide) {
            throw new CredencialesInvalidasException("Credenciales inválidas");
        }
        return usuario.get();
    }
}
