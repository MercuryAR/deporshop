export interface CarritoItem {
  productoId: number;
  nombre: string;
  precio: number;
  cantidad: number;
  subtotal: number;
  imagenUrl?: string;
  /** Stock del producto cuando el backend devolvió el carrito; puede faltar en carritos guardados antes. */
  stockDisponible?: number;
}

export interface Carrito {
  items: CarritoItem[];
  total: number;
  cantidad: number;
}
