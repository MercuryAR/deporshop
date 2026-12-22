import axios, { isAxiosError } from 'axios';
import type { AxiosInstance } from 'axios';
import type { Producto } from '../types/Producto';
import type { Categoria } from '../types/Categoria';
import type { Carrito } from '../types/Carrito';
import type { AuthResponse, LoginRequest, RegisterRequest } from '../types/Usuario';
import type { Pedido } from '../types/Pedido';
import { useAuthStore } from '../store/authStore';
import { mismaCuenta } from './jwt';

declare module 'axios' {
  interface AxiosRequestConfig {
    /** Token tal como estaba en el store al enviar el request (axios puede sanear el header). */
    tokenEnviado?: string;
    /** Ya se reintentó una vez con la sesión (de la misma cuenta) que otra pestaña guardó. */
    reintentoConOtraSesion?: boolean;
  }
}

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8080/api';

export const api: AxiosInstance = axios.create({
  baseURL: API_BASE_URL,
  headers: {
    'Content-Type': 'application/json',
  },
  // El carrito vive en la sesión HTTP del backend (@SessionScope). Sin esto, el
  // navegador no envía ni guarda la cookie de sesión en requests cross-origin
  // (front en :5173, back en :8080), y cada request cae en una sesión nueva y vacía.
  withCredentials: true,
});

// Agrega el JWT a cada request saliente.
api.interceptors.request.use((config) => {
  const token = useAuthStore.getState().token;
  if (token) {
    config.headers = config.headers ?? {};
    config.headers.Authorization = `Bearer ${token}`;
    config.tokenEnviado = token;
  }
  return config;
});

// Sesión vencida: un 401 en un request que llevó token significa que la API ya no lo acepta
// (vencido, firma de otro secreto o cuenta que ya no existe tras un redeploy). Se cierra la sesión
// sin tocar el carrito y `ProtectedRoute` lleva a /login con el aviso. En /auth/login y
// /auth/register un 401 significa credenciales incorrectas y lo maneja el formulario.
const RUTAS_DE_CREDENCIALES = /^\/?auth\/(login|register)(?:[?#]|$)/;

// Errores de requests rechazados porque, entre tanto, la pestaña pasó a otra cuenta (la que otra
// pestaña dejó guardada). No se reintentan: ver `esCambioDeCuenta`.
const erroresPorCambioDeCuenta = new WeakSet<object>();

/**
 * true si el request falló porque la sesión pasó a otra cuenta mientras estaba en curso. La
 * pantalla ya muestra la cuenta nueva; el usuario tiene que revisar y repetir la acción.
 */
export function esCambioDeCuenta(err: unknown): boolean {
  return typeof err === 'object' && err !== null && erroresPorCambioDeCuenta.has(err);
}

api.interceptors.response.use(undefined, (error: unknown) => {
  if (isAxiosError(error) && error.response?.status === 401 && error.config) {
    const config = error.config;
    const { url = '', tokenEnviado } = config;
    if (tokenEnviado && !RUTAS_DE_CREDENCIALES.test(url)) {
      useAuthStore.getState().expirarSesion(tokenEnviado);
      // Si en vez de cerrar se adoptó la sesión que otra pestaña guardó:
      // - misma cuenta (mismo uid y email en el token): se reintenta una vez con el token nuevo
      //   (lo pone el interceptor de request). Es seguro: la API rechazó el request sin procesarlo.
      // - otra cuenta: nunca se reintenta (un pedido quedaría a nombre de otra persona). El error
      //   vuelve al llamador marcado con `esCambioDeCuenta`.
      const tokenActual = useAuthStore.getState().token;
      if (tokenActual && tokenActual !== tokenEnviado) {
        if (mismaCuenta(tokenEnviado, tokenActual) && !config.reintentoConOtraSesion) {
          return api.request({ ...config, reintentoConOtraSesion: true });
        }
        if (!mismaCuenta(tokenEnviado, tokenActual)) erroresPorCambioDeCuenta.add(error);
      }
    }
  }
  return Promise.reject(error);
});

let sesionGuardadaValidada = false;

/**
 * Una vez por carga de la app: si hay un token guardado, comprueba que la API lo siga aceptando
 * con `GET /pedidos/mis-pedidos` (el único endpoint de lectura que exige sesión); el interceptor de
 * arriba cierra la sesión ante un 401. En /perfil ese mismo pedido ya está en curso y se comparte,
 * así que no suma requests. Un token con `exp` vencido ni llega acá: authStore lo descarta al hidratarse.
 */
export function validarSesionGuardada(): void {
  if (sesionGuardadaValidada) return;
  sesionGuardadaValidada = true;
  if (!useAuthStore.getState().token) return;
  // Errores de red o API dormida: no se decide nada; el 401 ya lo resolvió el interceptor.
  getMisPedidos().catch(() => undefined);
}

// La API puede tardar ~91 s en responder si estaba dormida. Solo para las lecturas del catálogo.
const TIMEOUT_CATALOGO_MS = 120_000;

// ============================================
// PRODUCTOS
// ============================================

export interface ProductoFiltros {
  categoriaId?: number | string;
  buscar?: string;
}

export async function getProductos(params?: ProductoFiltros): Promise<Producto[]> {
  const { data } = await api.get<Producto[]>('/productos', { params, timeout: TIMEOUT_CATALOGO_MS });
  return data;
}

export async function getProducto(id: number | string): Promise<Producto> {
  const { data } = await api.get<Producto>(`/productos/${id}`, { timeout: TIMEOUT_CATALOGO_MS });
  return data;
}

// ============================================
// CATEGORIAS
// ============================================

export async function getCategorias(): Promise<Categoria[]> {
  const { data } = await api.get<Categoria[]>('/categorias', { timeout: TIMEOUT_CATALOGO_MS });
  return data;
}

// ============================================
// CARRITO
// ============================================

export async function getCarrito(): Promise<Carrito> {
  const { data } = await api.get<Carrito>('/carrito');
  return data;
}

export async function addToCart(productoId: number, cantidad = 1): Promise<Carrito> {
  const { data } = await api.post<Carrito>('/carrito/agregar', null, {
    params: { productoId, cantidad },
  });
  return data;
}

export async function removeFromCart(productoId: number): Promise<void> {
  await api.delete(`/carrito/eliminar/${productoId}`);
}

export async function updateCartQty(productoId: number, cantidad: number): Promise<Carrito> {
  const { data } = await api.put<Carrito>(`/carrito/actualizar/${productoId}`, null, {
    params: { cantidad },
  });
  return data;
}

export async function clearCart(): Promise<void> {
  await api.delete('/carrito/limpiar');
}

export async function getCartTotal(): Promise<number> {
  const { data } = await api.get<number>('/carrito/total');
  return data;
}

// ============================================
// AUTH
// ============================================

export async function login(payload: LoginRequest): Promise<AuthResponse> {
  const { data } = await api.post<AuthResponse>('/auth/login', payload);
  return data;
}

export async function register(payload: RegisterRequest): Promise<AuthResponse> {
  const { data } = await api.post<AuthResponse>('/auth/register', payload);
  return data;
}

// ============================================
// PEDIDOS
// ============================================

export interface ItemPedidoRequest {
  productoId: number;
  cantidad: number;
}

export async function crearPedido(items: ItemPedidoRequest[]): Promise<Pedido> {
  const { data } = await api.post<Pedido>('/pedidos', { items });
  return data;
}

// Mientras hay un pedido en curso con el mismo token se comparte (la validación de sesión al cargar
// y /perfil lo piden a la vez). Con otro token (la pestaña adoptó otra sesión) se pide de nuevo.
let pedidoMisPedidos: { token: string | null; promesa: Promise<Pedido[]> } | null = null;

export function getMisPedidos(): Promise<Pedido[]> {
  const token = useAuthStore.getState().token;
  if (pedidoMisPedidos?.token === token) return pedidoMisPedidos.promesa;
  const actual = {
    token,
    promesa: api.get<Pedido[]>('/pedidos/mis-pedidos').then(({ data }) => data),
  };
  pedidoMisPedidos = actual;
  const limpiar = () => {
    if (pedidoMisPedidos === actual) pedidoMisPedidos = null;
  };
  actual.promesa.then(limpiar, limpiar);
  return actual.promesa;
}

// ============================================
// UTILIDADES
// ============================================

/**
 * Mensaje para mostrar al usuario a partir de un error de la API. Para 400, 404 y 409 usa el
 * texto que manda el backend ({ error } o el primer fieldErrors); para el resto, el fallback.
 */
export function mensajeDeError(err: unknown, fallback: string): string {
  if (!isAxiosError(err) || !err.response) return fallback;
  const { status, data } = err.response;
  if (![400, 404, 409].includes(status) || !data || typeof data !== 'object') return fallback;
  const cuerpo = data as { error?: unknown; fieldErrors?: Record<string, unknown> };
  const primerCampo = cuerpo.fieldErrors ? Object.values(cuerpo.fieldErrors)[0] : undefined;
  if (typeof primerCampo === 'string' && primerCampo) return primerCampo;
  if (typeof cuerpo.error === 'string' && cuerpo.error && cuerpo.error !== 'Error de validación') return cuerpo.error;
  return fallback;
}

/**
 * Resumen de un error para la consola, sin cabeceras, cuerpo ni token: método, ruta relativa (sin
 * query) y status, o el código de axios si no hubo respuesta. Loguear el AxiosError completo
 * vuelca `config.headers.Authorization` con el JWT en la consola del navegador.
 */
export function resumenDeError(err: unknown): string {
  if (isAxiosError(err)) {
    const metodo = (err.config?.method ?? '').toUpperCase() || 'REQUEST';
    const ruta = (err.config?.url ?? '').split(/[?#]/)[0] || '(sin ruta)';
    const resultado = err.response ? String(err.response.status) : (err.code ?? 'sin respuesta');
    return `${metodo} ${ruta} → ${resultado}`;
  }
  if (err instanceof Error) return `${err.name}: ${err.message}`;
  return typeof err;
}

/** `console.error` con el contexto y el resumen de `resumenDeError`, nunca el objeto de error. */
export function logError(contexto: string, err: unknown): void {
  console.error(`${contexto}: ${resumenDeError(err)}`);
}

export function formatearPrecio(precio: number): string {
  return new Intl.NumberFormat('es-AR', {
    style: 'currency',
    currency: 'ARS',
  }).format(precio);
}
