package com.deporshop.dto;

import com.deporshop.service.CantidadPermitida;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * Solo productoId y cantidad: si el cliente manda precio, subtotal u otros campos se ignoran
 * (el precio sale siempre del Producto en la base).
 */
@Data
public class ItemPedidoRequest {

    @NotNull(message = "El producto es obligatorio")
    public Long productoId;

    @NotNull(message = CantidadPermitida.MENSAJE_RANGO)
    @Min(value = 1, message = CantidadPermitida.MENSAJE_RANGO)
    @Max(value = CantidadPermitida.MAXIMO_POR_PRODUCTO, message = CantidadPermitida.MENSAJE_RANGO)
    public Integer cantidad;
}
