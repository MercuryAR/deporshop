package com.deporshop.repository;

import com.deporshop.model.Producto;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ProductoRepository extends JpaRepository<Producto, Long> {
    List<Producto> findByCategoria_Id(Long categoriaId);
    List<Producto> findByNombreContainingIgnoreCase(String nombre);

    /**
     * Descuenta stock solo si alcanza, en una única sentencia: la base bloquea la fila durante
     * el UPDATE y evalúa la condición sobre el valor vigente, así dos pedidos simultáneos no
     * pueden vender la misma unidad. Devuelve 1 si descontó y 0 si no había stock suficiente.
     * Tiene que correr dentro de la transacción del pedido para que un rechazo posterior lo deshaga.
     * Es SQL nativo porque en JPQL Hibernate castea el parámetro con el columnDefinition de stock
     * ("INTEGER DEFAULT 0") y H2 rechaza la sentencia.
     */
    @Modifying
    @Query(value = "update productos set stock = stock - :cantidad where id = :id and stock >= :cantidad",
        nativeQuery = true)
    int descontarStockSiAlcanza(@Param("id") Long id, @Param("cantidad") int cantidad);

    @Query("select p.stock from Producto p where p.id = :id")
    Integer consultarStock(@Param("id") Long id);
}
