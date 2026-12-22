import { useState } from 'react';
import type { ReactNode } from 'react';
import { Navigate, useLocation } from 'react-router-dom';
import { useAuthStore } from '../store/authStore';

interface ProtectedRouteProps {
  children: ReactNode;
}

/** Estado que recibe /login al llegar desde una ruta protegida. */
export interface EstadoLogin {
  from?: { pathname: string; search?: string; hash?: string };
  sesionVencida?: boolean;
}

export default function ProtectedRoute({ children }: ProtectedRouteProps) {
  const isAuthenticated = useAuthStore((s) => s.isAuthenticated);
  const motivoCierre = useAuthStore((s) => s.motivoCierre);
  const location = useLocation();
  // Cierre manual con esta pantalla abierta: al inicio. Si se entró ya sin sesión, siempre va a
  // /login (aunque antes haya habido un cierre manual).
  const [montadaConSesion] = useState(isAuthenticated);

  if (!isAuthenticated) {
    if (montadaConSesion && motivoCierre === 'manual') {
      return <Navigate to="/" replace />;
    }
    // Sesión vencida (acá o antes en otra pantalla, en esta misma carga de la app): /login con aviso.
    const estado: EstadoLogin = {
      from: { pathname: location.pathname, search: location.search, hash: location.hash },
      sesionVencida: motivoCierre === 'vencida',
    };
    return <Navigate to="/login" state={estado} replace />;
  }

  return <>{children}</>;
}
