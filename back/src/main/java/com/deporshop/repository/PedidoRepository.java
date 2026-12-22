package com.deporshop.repository;

import com.deporshop.model.Pedido;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Las consultas que devuelven pedidos para la API traen el usuario y los ítems en la misma consulta:
 * con open-in-view apagado no hay sesión de base al serializar la respuesta. El usuario va en el grafo
 * aunque sea EAGER: un grafo de tipo FETCH vuelve perezoso lo que no nombra, y las entidades se leen
 * por campo público, que en un proxy de Hibernate queda en null.
 */
@Repository
public interface PedidoRepository extends JpaRepository<Pedido, Long> {

    @EntityGraph(attributePaths = {"usuario", "items"})
    List<Pedido> findByUsuario_IdOrderByFechaDesc(Long usuarioId);

    @Override
    @EntityGraph(attributePaths = {"usuario", "items"})
    Optional<Pedido> findById(Long id);
}
