import { useEffect, useLayoutEffect, useRef } from 'react';
import { useLocation, useNavigationType } from 'react-router-dom';

// El repo usa <BrowserRouter> (modo declarativo) y <ScrollRestoration> de React Router solo
// funciona con un data router; por eso el scroll se maneja acá:
// - Navegación nueva (link, botón, navigate()): empieza arriba, o en el elemento del #hash si lo hay.
// - Atrás/adelante del navegador (POP) y recarga: vuelve a la posición que tenía esa entrada (si no
//   hay una guardada, por ejemplo al abrir un link directo, se comporta como una navegación nueva).
// El salto es siempre instantáneo: html tiene `scroll-behavior: smooth` (index.css) y un cambio de
// página animado molesta a quien pide `prefers-reduced-motion`.

const CLAVE_STORAGE = 'deporshop-scroll';
const MAX_ENTRADAS = 50;
// La página de destino puede seguir cargando (detalle de producto, catálogo); mientras no alcance
// la altura necesaria se reintenta, hasta este límite o hasta que el usuario haga scroll.
const ESPERA_MAX_MS = 3_000;

function leerPosiciones(): Map<string, number> {
  try {
    const guardadas = JSON.parse(sessionStorage.getItem(CLAVE_STORAGE) ?? '[]') as unknown;
    if (Array.isArray(guardadas)) {
      return new Map(
        guardadas.filter(
          (e): e is [string, number] => Array.isArray(e) && typeof e[0] === 'string' && typeof e[1] === 'number',
        ),
      );
    }
  } catch {
    // sessionStorage no disponible o con datos inválidos: se empieza de cero.
  }
  return new Map();
}

// Posición de scroll por entrada del historial (location.key), compartida mientras viva la pestaña.
const posiciones = leerPosiciones();

// La primera entrada de cada documento tiene key "default" en React Router, así que una posición
// guardada con esa key puede ser de otra carga. Solo se restaura si el documento se recargó o se
// volvió a él con atrás/adelante; si se abrió una URL nueva, empieza como una navegación nueva.
const tipoCarga = (performance.getEntriesByType('navigation')[0] as PerformanceNavigationTiming | undefined)?.type;
if (tipoCarga !== 'reload' && tipoCarga !== 'back_forward') posiciones.delete('default');

function guardarPosicion(key: string, y: number) {
  posiciones.delete(key);
  posiciones.set(key, y);
  if (posiciones.size > MAX_ENTRADAS) posiciones.delete(posiciones.keys().next().value!);
}

function persistirPosiciones() {
  try {
    sessionStorage.setItem(CLAVE_STORAGE, JSON.stringify([...posiciones]));
  } catch {
    // Sin sessionStorage solo se pierde la restauración tras recargar.
  }
}

// Si el usuario empieza a moverse por la página, se deja de forzar la posición.
const EVENTOS_DEL_USUARIO = ['wheel', 'touchstart', 'keydown', 'pointerdown'] as const;

function irA(y: number) {
  window.scrollTo({ top: Math.max(0, y), left: 0, behavior: 'instant' });
}

/** Lleva el scroll a `destino()` y reintenta mientras la página no sea lo bastante alta. */
function llevarScroll(destino: () => number | null): () => void {
  const inicio = performance.now();
  let frame = 0;
  const cancelar = () => {
    cancelAnimationFrame(frame);
    for (const evento of EVENTOS_DEL_USUARIO) window.removeEventListener(evento, cancelar);
  };
  const intentar = () => {
    const y = destino();
    if (y !== null) irA(y);
    const maximo = document.documentElement.scrollHeight - window.innerHeight;
    const pendiente = y === null || y > maximo + 1;
    if (pendiente && performance.now() - inicio < ESPERA_MAX_MS) frame = requestAnimationFrame(intentar);
    else cancelar();
  };
  for (const evento of EVENTOS_DEL_USUARIO) window.addEventListener(evento, cancelar, { passive: true });
  intentar();
  return cancelar;
}

function posicionDelHash(hash: string): number | null {
  let id: string;
  try {
    id = decodeURIComponent(hash.slice(1));
  } catch {
    id = hash.slice(1);
  }
  const elemento = id ? document.getElementById(id) : null;
  if (!elemento) return null;
  // Posición de layout con offsetTop: <main> entra con una animación de translateY (fadeIn en
  // index.css) que getBoundingClientRect sí contaría.
  let top = 0;
  for (let el: HTMLElement | null = elemento; el; el = el.offsetParent as HTMLElement | null) top += el.offsetTop;
  // El header es sticky: se descuenta su alto para que no tape el destino.
  const alturaHeader = document.querySelector('header')?.offsetHeight ?? 0;
  return top - alturaHeader;
}

export default function ScrollAlNavegar() {
  const { key, hash } = useLocation();
  const tipoNavegacion = useNavigationType();
  const claveActual = useRef(key);

  // El navegador no restaura bien el scroll de una SPA (la página nueva aún no tiene su altura).
  useEffect(() => {
    if (!('scrollRestoration' in window.history)) return;
    const anterior = window.history.scrollRestoration;
    window.history.scrollRestoration = 'manual';
    return () => {
      window.history.scrollRestoration = anterior;
    };
  }, []);

  // Registra la posición de la entrada actual mientras el usuario scrollea.
  useEffect(() => {
    let frame = 0;
    const alScrollear = () => {
      if (frame) return;
      frame = requestAnimationFrame(() => {
        frame = 0;
        guardarPosicion(claveActual.current, window.scrollY);
      });
    };
    window.addEventListener('scroll', alScrollear, { passive: true });
    window.addEventListener('pagehide', persistirPosiciones);
    return () => {
      cancelAnimationFrame(frame);
      window.removeEventListener('scroll', alScrollear);
      window.removeEventListener('pagehide', persistirPosiciones);
      persistirPosiciones();
    };
  }, []);

  // Antes de pintar la página nueva, así no se ve un frame en la posición de la anterior.
  useLayoutEffect(() => {
    claveActual.current = key;
    const guardada = posiciones.get(key);
    if (tipoNavegacion === 'POP' && guardada !== undefined) return llevarScroll(() => guardada);
    irA(0);
    if (hash.length > 1) return llevarScroll(() => posicionDelHash(hash));
    // hash y tipo de navegación cambian junto con key (cada entrada del historial tiene la suya).
  }, [key, hash, tipoNavegacion]);

  return null;
}
