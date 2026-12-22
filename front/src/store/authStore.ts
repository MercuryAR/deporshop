import { create } from 'zustand';
import { persist } from 'zustand/middleware';
import * as api from '../services/api';
import { tokenVencido } from '../services/jwt';
import type { Usuario } from '../types/Usuario';

/**
 * Por qué terminó la última sesión, para que `ProtectedRoute` decida a dónde llevar al usuario
 * (cierre manual con la pantalla abierta → inicio; vencida → /login con aviso). Se guarda junto con
 * la sesión para que otras pestañas reciban el mismo motivo; un login nuevo lo vuelve a null.
 */
export type MotivoCierre = 'manual' | 'vencida' | null;

interface AuthState {
  user: Usuario | null;
  token: string | null;
  isAuthenticated: boolean;
  loading: boolean;
  error: string | null;
  motivoCierre: MotivoCierre;
  login: (email: string, password: string) => Promise<void>;
  register: (nombre: string, email: string, password: string) => Promise<void>;
  /** Cierre de sesión pedido por el usuario. No toca el carrito. */
  logout: () => void;
  /**
   * Cierra la sesión porque la API rechazó `tokenRechazado` (401). No toca el carrito.
   * - Si ese ya no es el token de esta pestaña (otro 401 simultáneo ya la cerró, o hubo un login
   *   nuevo), no hace nada.
   * - Si otra pestaña ya guardó un token distinto (volvió a iniciar sesión), adopta esa sesión en
   *   vez de borrarla.
   */
  expirarSesion: (tokenRechazado: string | null) => void;
}

type SesionGuardada = Pick<AuthState, 'user' | 'token' | 'isAuthenticated' | 'motivoCierre'>;

const CLAVE_ALMACENAMIENTO = 'deporshop-auth';
const sinSesion = { user: null, token: null, isAuthenticated: false } as const;

function tokenGuardado(): string | null {
  try {
    const crudo = localStorage.getItem(CLAVE_ALMACENAMIENTO);
    const token = crudo ? (JSON.parse(crudo) as { state?: { token?: unknown } }).state?.token : null;
    return typeof token === 'string' && token ? token : null;
  } catch {
    return null;
  }
}

function hayAlgoGuardado(): boolean {
  try {
    const crudo = localStorage.getItem(CLAVE_ALMACENAMIENTO);
    const state = crudo ? (JSON.parse(crudo) as { state?: Partial<SesionGuardada> }).state : undefined;
    return Boolean(state?.token || state?.isAuthenticated || state?.user);
  } catch {
    return false;
  }
}

/**
 * Corrige lo guardado antes del primer render (se aplica al hidratar y al rehidratar):
 * sin token no hay sesión, y un token con `exp` vencido se descarta sin pedir nada a la API.
 */
function sesionCoherente(guardada: Partial<SesionGuardada> | undefined): Partial<AuthState> {
  const token = typeof guardada?.token === 'string' && guardada.token ? guardada.token : null;
  const motivo = guardada?.motivoCierre;
  const motivoGuardado: MotivoCierre = motivo === 'manual' || motivo === 'vencida' ? motivo : null;
  if (!token || !guardada?.isAuthenticated) return { ...sinSesion, motivoCierre: motivoGuardado };
  if (tokenVencido(token)) return { ...sinSesion, motivoCierre: 'vencida' };
  return { user: guardada.user ?? null, token, isAuthenticated: true, motivoCierre: null };
}

export const useAuthStore = create<AuthState>()(
  persist(
    (set, get) => ({
      ...sinSesion,
      loading: false,
      error: null,
      motivoCierre: null,

      login: async (email, password) => {
        set({ loading: true, error: null });
        try {
          const { token, usuario } = await api.login({ email, password });
          set({ user: usuario, token, isAuthenticated: true, loading: false, motivoCierre: null });
        } catch (err) {
          set({ loading: false, error: 'No se pudo iniciar sesión. Verifica tus credenciales.' });
          throw err;
        }
      },

      register: async (nombre, email, password) => {
        set({ loading: true, error: null });
        try {
          const { token, usuario } = await api.register({ nombre, email, password });
          set({ user: usuario, token, isAuthenticated: true, loading: false, motivoCierre: null });
        } catch (err) {
          set({ loading: false, error: 'No se pudo crear la cuenta. Intenta nuevamente.' });
          throw err;
        }
      },

      logout: () => {
        set({ ...sinSesion, motivoCierre: 'manual' });
      },

      expirarSesion: (tokenRechazado) => {
        const { token } = get();
        if (!token || token !== tokenRechazado) return;
        const guardado = tokenGuardado();
        if (guardado && guardado !== tokenRechazado) {
          void useAuthStore.persist.rehydrate();
          return;
        }
        set({ ...sinSesion, motivoCierre: 'vencida' });
      },
    }),
    {
      name: CLAVE_ALMACENAMIENTO,
      partialize: (state): SesionGuardada => ({
        user: state.user,
        token: state.token,
        isAuthenticated: state.isAuthenticated,
        motivoCierre: state.motivoCierre,
      }),
      merge: (guardada, actual) => ({ ...actual, ...sesionCoherente(guardada as Partial<SesionGuardada> | undefined) }),
    },
  ),
);

// La hidratación con localStorage es síncrona: si descartó lo guardado (sin token, incoherente o con
// `exp` vencido), también se limpia el almacenamiento para que no quede un token muerto guardado.
if (!useAuthStore.getState().token && hayAlgoGuardado()) {
  useAuthStore.setState({});
}

// Login o cierre de sesión en otra pestaña: esta pestaña adopta el mismo estado.
if (typeof window !== 'undefined') {
  window.addEventListener('storage', (e) => {
    if (e.key === CLAVE_ALMACENAMIENTO || e.key === null) void useAuthStore.persist.rehydrate();
  });
}
