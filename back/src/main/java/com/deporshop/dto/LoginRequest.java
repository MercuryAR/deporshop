package com.deporshop.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class LoginRequest {

    @NotBlank(message = "El email es obligatorio")
    @Email(message = "El email debe ser válido")
    @Size(max = RegisterRequest.MAXIMO_TEXTO, message = "El email puede tener como máximo 255 caracteres")
    public String email;

    /** Sin máximo propio: una clave de más de 72 bytes responde 401 como cualquier clave incorrecta. */
    @NotBlank(message = "La contraseña es obligatoria")
    public String password;
}
