package com.deporshop.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "usuarios")
@Data
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
public class Usuario {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false, unique = true)
    public String email;

    @Column(nullable = false)
    @JsonIgnore
    public String password;

    @Column(nullable = false)
    public String nombre;

    @Column(name = "fecha_registro", nullable = false)
    public LocalDateTime fechaRegistro;

    /**
     * Identificador aleatorio de esta cuenta, incluido en cada JWT que emite.
     * A diferencia del id numérico, no se repite si la base se vacía y alguien
     * vuelve a registrar el mismo email, así que un token viejo no sirve para la cuenta nueva.
     */
    @Column(name = "uid", nullable = false, unique = true, updatable = false, length = 36)
    @JsonIgnore
    public String uid;

    public Usuario() {
    }

    public Usuario(String nombre, String email, String password) {
        this.nombre = nombre;
        this.email = email;
        this.password = password;
    }

    @PrePersist
    protected void onCreate() {
        this.fechaRegistro = LocalDateTime.now();
        if (this.uid == null) {
            this.uid = UUID.randomUUID().toString();
        }
    }
}
