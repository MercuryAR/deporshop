package com.deporshop.service;

import com.deporshop.dto.ItemPedidoRequest;
import com.deporshop.exception.AccesoNoAutorizadoException;
import com.deporshop.exception.CantidadInvalidaException;
import com.deporshop.exception.CarritoVacioException;
import com.deporshop.exception.RecursoNoEncontradoException;
import com.deporshop.exception.StockInsuficienteException;
import com.deporshop.model.Pedido;
import com.deporshop.model.PedidoItem;
import com.deporshop.model.Producto;
import com.deporshop.model.Usuario;
import com.deporshop.repository.PedidoRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

@Service
public class PedidoService {

    @Autowired
    private PedidoRepository pedidoRepository;

    @Autowired
    private ProductoService productoService;

    @Autowired
    private UsuarioService usuarioService;

    /**
     * Los precios se recalculan siempre a partir del Producto real en el servidor
     * (nunca se confía en un precio que mande el cliente), y el pedido se arma con
     * los items que el cliente indica en el request en lugar de depender del
     * carrito de sesión HTTP, que no persiste de forma confiable entre recargas
     * de página cuando frontend y backend están en orígenes distintos.
     *
     * Stock: todo o nada, en una sola transacción. Los items del mismo producto se suman;
     * cada producto se descuenta con un UPDATE condicional (stock >= cantidad), en orden de id
     * para que dos pedidos con varios productos no se bloqueen entre sí. Si alguno no alcanza
     * se lanza StockInsuficienteException y el rollback deshace lo ya descontado.
     */
    @Transactional
    public Pedido crear(String emailUsuario, List<ItemPedidoRequest> itemsSolicitados) {
        if (itemsSolicitados == null || itemsSolicitados.isEmpty()) {
            throw new CarritoVacioException("El pedido debe tener al menos un producto");
        }

        // Suma por producto, conservando el orden en que llegaron.
        Map<Long, Integer> cantidades = new LinkedHashMap<>();
        for (ItemPedidoRequest solicitado : itemsSolicitados) {
            if (solicitado == null || solicitado.productoId == null || solicitado.cantidad == null) {
                throw new CantidadInvalidaException("Cada producto del pedido tiene que indicar productoId y cantidad.");
            }
            CantidadPermitida.validar(solicitado.cantidad);
            cantidades.merge(solicitado.productoId, solicitado.cantidad, Integer::sum);
        }

        Usuario usuario = usuarioService.buscarPorEmail(emailUsuario)
            .orElseThrow(() -> new RecursoNoEncontradoException("Usuario no encontrado"));

        Map<Long, Producto> productos = new LinkedHashMap<>();
        for (Map.Entry<Long, Integer> entrada : cantidades.entrySet()) {
            Producto producto = productoService.obtenerPorId(entrada.getKey())
                .orElseThrow(() -> new RecursoNoEncontradoException(
                    "Uno de los productos del pedido ya no existe."));
            if (entrada.getValue() > CantidadPermitida.MAXIMO_POR_PRODUCTO) {
                throw new CantidadInvalidaException("Podés pedir hasta " + CantidadPermitida.MAXIMO_POR_PRODUCTO
                    + " unidades de «" + producto.nombre + "».");
            }
            productos.put(producto.id, producto);
        }

        for (Long productoId : new TreeSet<>(cantidades.keySet())) {
            int cantidad = cantidades.get(productoId);
            if (!productoService.descontarStockSiAlcanza(productoId, cantidad)) {
                int disponibles = productoService.consultarStock(productoId);
                throw new StockInsuficienteException(
                    CantidadPermitida.mensajeSinStock(productos.get(productoId).nombre, disponibles));
            }
        }

        List<PedidoItem> items = new ArrayList<>();
        for (Map.Entry<Long, Integer> entrada : cantidades.entrySet()) {
            Producto producto = productos.get(entrada.getKey());
            double precio = producto.getPrecioConDescuento();
            int cantidad = entrada.getValue();
            items.add(new PedidoItem(producto.id, producto.nombre, precio, cantidad, precio * cantidad));
        }

        double total = items.stream().mapToDouble(item -> item.subtotal).sum();

        Pedido pedido = new Pedido();
        pedido.usuario = usuario;
        pedido.items = items;
        pedido.total = total;
        pedido.estado = "CONFIRMADO";

        return pedidoRepository.save(pedido);
    }

    @Transactional(readOnly = true)
    public List<Pedido> obtenerPorUsuario(String emailUsuario) {
        Usuario usuario = usuarioService.buscarPorEmail(emailUsuario)
            .orElseThrow(() -> new RecursoNoEncontradoException("Usuario no encontrado"));
        return pedidoRepository.findByUsuario_IdOrderByFechaDesc(usuario.id);
    }

    @Transactional(readOnly = true)
    public Pedido obtenerPorId(Long id, String emailUsuario) {
        Pedido pedido = pedidoRepository.findById(id)
            .orElseThrow(() -> new RecursoNoEncontradoException("Pedido no encontrado"));

        if (!pedido.usuario.email.equals(emailUsuario)) {
            throw new AccesoNoAutorizadoException("No tenés acceso a este pedido");
        }

        return pedido;
    }
}
