import { useEffect, useRef, useState } from 'react';
import { useProductStore } from '../store/productStore';
import Icon from './Icons';

interface AvisoCategoriasProps {
  /** Solo el botón, con el estilo de los links: para la barra de navegación de escritorio. */
  compacto?: boolean;
  /**
   * Elemento que reemplaza al aviso cuando el reintento sale bien (la primera categoría). Si el foco
   * estaba en el botón, pasa ahí en vez de perderse en <body>.
   */
  destinoFoco?: () => HTMLElement | null | undefined;
  className?: string;
}

// Último elemento que recibió el foco. Cuando un elemento enfocado se quita del DOM no hay un
// evento nuevo, así que esto sigue apuntando al botón y permite saber que el foco estaba en él.
let ultimoConFoco: EventTarget | null = null;
if (typeof document !== 'undefined') {
  document.addEventListener('focusin', (e) => {
    ultimoConFoco = e.target;
  });
}

// Falló solo la carga de categorías: los productos siguen a la vista y este aviso reemplaza a las
// categorías donde se listan, con un botón que vuelve a pedir solo las categorías. Si la API está
// dormida, el reintento muestra además el aviso de arranque del header (AvisoArranque). El anuncio
// para lectores de pantalla lo hace AnuncioCategorias, una sola vez para toda la página.
export default function AvisoCategorias({ compacto = false, destinoFoco, className = '' }: AvisoCategoriasProps) {
  const visible = useProductStore((s) => s.errorCategorias && s.categorias.length === 0);
  const cargando = useProductStore((s) => s.cargandoCategorias);
  const fetchCategorias = useProductStore((s) => s.fetchCategorias);
  const boton = useRef<HTMLButtonElement | null>(null);
  const destino = useRef(destinoFoco);
  destino.current = destinoFoco;

  // Corre cuando el aviso deja de mostrarse o se desmonta (el ítem del menú móvil desaparece con él).
  useEffect(() => {
    if (!visible) return;
    return () => {
      const anterior = boton.current;
      const focoPerdido = !document.activeElement || document.activeElement === document.body;
      // Si se desmontó por otra causa (cambio de página) el error sigue y no se mueve nada.
      const recuperadas = !useProductStore.getState().errorCategorias;
      if (anterior && !anterior.isConnected && ultimoConFoco === anterior && focoPerdido && recuperadas) {
        destino.current?.()?.focus();
      }
    };
  }, [visible]);

  const reintentar = () => {
    // aria-disabled en vez de disabled: así el foco no se pierde mientras se reintenta.
    if (!cargando) fetchCategorias();
  };
  // Guarda el botón aunque React después ponga el ref en null, para compararlo con ultimoConFoco.
  const guardarBoton = (el: HTMLButtonElement | null) => {
    if (el) boton.current = el;
  };

  if (!visible) return null;

  if (compacto) {
    return (
      <button
        ref={guardarBoton}
        type="button"
        onClick={reintentar}
        aria-disabled={cargando}
        className={`inline-flex items-center gap-1.5 text-label-sm font-semibold whitespace-nowrap text-esmeralda transition-colors hover:text-esmeralda-oscuro aria-disabled:text-musgo aria-disabled:cursor-wait ${className}`}
      >
        <Icon name="rotate" size={14} />
        {cargando ? 'Cargando categorías…' : 'Reintentar categorías'}
      </button>
    );
  }

  return (
    <span className={`inline-flex flex-wrap items-center gap-x-2 gap-y-1 text-body-sm text-musgo ${className}`}>
      No pudimos cargar las categorías.
      <button
        ref={guardarBoton}
        type="button"
        className="btn-text btn-sm px-2 py-1 aria-disabled:text-musgo aria-disabled:cursor-wait"
        onClick={reintentar}
        aria-disabled={cargando}
        aria-label={cargando ? 'Reintentando cargar las categorías' : 'Reintentar cargar las categorías'}
      >
        <Icon name="rotate" size={14} />
        {cargando ? 'Reintentando…' : 'Reintentar'}
      </button>
    </span>
  );
}

/**
 * Región role="status" única (va en el header, presente en todas las páginas): anuncia una vez que
 * fallaron las categorías y, si después se recuperan, que ya están cargadas. Los avisos visibles no
 * son regiones vivas, así no se repite el anuncio donde aparecen dos (header y filtros).
 */
export function AnuncioCategorias() {
  const fallo = useProductStore((s) => s.errorCategorias && s.categorias.length === 0);
  const [mensaje, setMensaje] = useState('');
  const huboFallo = useRef(false);

  useEffect(() => {
    if (fallo) {
      huboFallo.current = true;
      setMensaje('No pudimos cargar las categorías. Podés reintentar con el botón Reintentar.');
    } else if (huboFallo.current) {
      huboFallo.current = false;
      setMensaje('Categorías cargadas.');
    }
  }, [fallo]);

  return (
    <div role="status" className="sr-only">
      {mensaje}
    </div>
  );
}
