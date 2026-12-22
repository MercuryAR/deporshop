package com.deporshop.dto;

import com.deporshop.validation.MaximoBytesUtf8;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** Los máximos siguen a las columnas de {@code Usuario} (255) y al límite de BCrypt (72 bytes). */
@Data
public class RegisterRequest {

    public static final int MAXIMO_TEXTO = 255;
    public static final int MAXIMO_BYTES_PASSWORD = 72;

    @NotBlank(message = "El nombre es obligatorio")
    @Size(max = MAXIMO_TEXTO, message = "El nombre puede tener como máximo 255 caracteres")
    public String nombre;

    @NotBlank(message = "El email es obligatorio")
    @Email(message = "El email debe ser válido")
    @Size(max = MAXIMO_TEXTO, message = "El email puede tener como máximo 255 caracteres")
    public String email;

    @NotBlank(message = "La contraseña es obligatoria")
    @Size(min = 6, message = "La contraseña debe tener al menos 6 caracteres")
    @MaximoBytesUtf8(value = MAXIMO_BYTES_PASSWORD,
        message = "La contraseña puede tener como máximo 72 caracteres (menos si usa acentos o símbolos)")
    public String password;
}
