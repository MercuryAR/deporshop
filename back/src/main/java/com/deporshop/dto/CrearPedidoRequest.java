package com.deporshop.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
public class CrearPedidoRequest {

    /** Tope de líneas por pedido, para acotar el trabajo de un solo request. */
    public static final int MAXIMO_ITEMS = 50;

    @NotEmpty(message = "El pedido debe tener al menos un producto")
    @Size(max = MAXIMO_ITEMS, message = "Un pedido puede tener hasta " + MAXIMO_ITEMS + " ítems.")
    @Valid
    public List<ItemPedidoRequest> items;
}
