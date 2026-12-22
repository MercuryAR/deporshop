import { create } from 'zustand';
import * as api from '../services/api';
import type { Producto } from '../types/Producto';
import type { Categoria } from '../types/Categoria';

export type OrdenCriterio = 'relevancia' | 'precio-asc' | 'precio-desc' | 'nombre' | 'rating';

interface Filtros {
  categoriaId: number | 'all';
  buscar: string;
  soloEnStock: boolean;
  soloConDescuento: boolean;
  ordenar: OrdenCriterio;
}

interface ProductState {
  productos: Producto[];
  categorias: Categoria[];
  filtros: Filtros;
  /** Hubo al menos una carga exitosa; mientras sea false se muestra el esqueleto o el error. */
  productosCargados: boolean;
  cargandoProductos: boolean;
  cargandoCategorias: boolean;
  /** Falló la última carga de categorías y no hay ninguna para mostrar (los productos pueden estar bien). */
  errorCategorias: boolean;
  /** Lo informa el detalle de producto, para que el header muestre el aviso de demora. */
  cargandoDetalle: boolean;
  error: string | null;

  setCargandoDetalle: (cargando: boolean) => void;
  fetchProductos: () => Promise<void>;
  fetchCategorias: () => Promise<void>;
  fetchCatalogo: () => Promise<void>;
  setFiltro: <K extends keyof Filtros>(key: K, value: Filtros[K]) => void;
  resetFiltros: () => void;
  getProductosFiltrados: () => Producto[];
}

const filtrosIniciales: Filtros = {
  categoriaId: 'all',
  buscar: '',
  soloEnStock: false,
  soloConDescuento: false,
  ordenar: 'relevancia',
};

function ordenarProductos(productos: Producto[], criterio: OrdenCriterio): Producto[] {
  const sorted = [...productos];
  switch (criterio) {
    case 'precio-asc':
      return sorted.sort(
        (a, b) => a.precio * (1 - a.descuento / 100) - b.precio * (1 - b.descuento / 100),
      );
    case 'precio-desc':
      return sorted.sort(
        (a, b) => b.precio * (1 - b.descuento / 100) - a.precio * (1 - a.descuento / 100),
      );
    case 'nombre':
      return sorted.sort((a, b) => a.nombre.localeCompare(b.nombre));
    case 'rating':
      return sorted.sort((a, b) => b.rating - a.rating);
    default:
      return sorted;
  }
}

// Varias pantallas piden el catálogo al montar: mientras hay un pedido en curso se comparte,
// así no se acumulan con la API dormida ni una respuesta vieja pisa a una nueva.
let pedidoProductos: Promise<void> | null = null;
let pedidoCategorias: Promise<void> | null = null;

export const useProductStore = create<ProductState>()((set, get) => ({
  productos: [],
  categorias: [],
  filtros: filtrosIniciales,
  productosCargados: false,
  cargandoProductos: false,
  cargandoCategorias: false,
  errorCategorias: false,
  cargandoDetalle: false,
  error: null,

  fetchProductos: () => {
    pedidoProductos ??= (async () => {
      set({ error: null, cargandoProductos: true });
      try {
        const productos = await api.getProductos();
        set({ productos, productosCargados: true });
      } catch (err) {
        api.logError('Error al cargar productos', err);
        // Si ya hay productos en pantalla se mantienen, aunque falle la actualización.
        if (!get().productosCargados) {
          set({ error: 'No pudimos cargar los productos. Intentá de nuevo en unos minutos.' });
        }
      } finally {
        pedidoProductos = null;
        set({ cargandoProductos: false });
      }
    })();
    return pedidoProductos;
  },

  fetchCategorias: () => {
    pedidoCategorias ??= (async () => {
      set({ cargandoCategorias: true });
      try {
        const categorias = await api.getCategorias();
        set({ categorias, errorCategorias: false });
      } catch (err) {
        api.logError('Error al cargar categorías', err);
        // Como con los productos: si ya había categorías se mantienen y no se avisa nada.
        if (get().categorias.length === 0) set({ errorCategorias: true });
      } finally {
        pedidoCategorias = null;
        set({ cargandoCategorias: false });
      }
    })();
    return pedidoCategorias;
  },

  fetchCatalogo: async () => {
    await Promise.all([get().fetchProductos(), get().fetchCategorias()]);
  },

  setCargandoDetalle: (cargando) => set({ cargandoDetalle: cargando }),

  setFiltro: (key, value) => {
    set((state) => ({ filtros: { ...state.filtros, [key]: value } }));
  },

  resetFiltros: () => set({ filtros: filtrosIniciales }),

  getProductosFiltrados: () => {
    const { productos, filtros } = get();
    let resultado = [...productos];

    if (filtros.categoriaId !== 'all') {
      resultado = resultado.filter((p) => p.categoria?.id === filtros.categoriaId);
    }
    if (filtros.buscar.trim()) {
      const termino = filtros.buscar.trim().toLowerCase();
      resultado = resultado.filter(
        (p) =>
          p.nombre.toLowerCase().includes(termino) ||
          p.descripcion?.toLowerCase().includes(termino),
      );
    }
    if (filtros.soloEnStock) {
      resultado = resultado.filter((p) => p.stock > 0);
    }
    if (filtros.soloConDescuento) {
      resultado = resultado.filter((p) => p.descuento > 0);
    }

    return ordenarProductos(resultado, filtros.ordenar);
  },
}));
