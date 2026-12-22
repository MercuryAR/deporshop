import { useState } from 'react';
import { isAxiosError } from 'axios';
import { useLocation, useNavigate } from 'react-router-dom';
import { useAuthStore } from '../store/authStore';
import { mensajeDeError } from '../services/api';
import type { EstadoLogin } from './ProtectedRoute';

const DESTINO_POR_DEFECTO = '/perfil';

// Caracteres de control: el parser de URL los descarta, así "/\t/otro.sitio" se volvería "//otro.sitio".
function tieneCaracteresDeControl(texto: string): boolean {
  return [...texto].some((c) => c.charCodeAt(0) < 0x20 || c.charCodeAt(0) === 0x7f);
}

/**
 * A dónde volver después de iniciar sesión: la ruta protegida de la que vino el usuario. Solo se
 * aceptan rutas internas: empiezan con "/" pero no con "//" ni "/\", no tienen caracteres de
 * control y resuelven al mismo origen. Nunca /login. Si no, /perfil.
 */
function destinoTrasLogin(estado: EstadoLogin | null): string {
  const from = estado?.from;
  if (!from || typeof from.pathname !== 'string') return DESTINO_POR_DEFECTO;
  const destino = `${from.pathname}${typeof from.search === 'string' ? from.search : ''}${typeof from.hash === 'string' ? from.hash : ''}`;
  if (!destino.startsWith('/') || destino.startsWith('//') || destino.startsWith('/\\')) return DESTINO_POR_DEFECTO;
  if (tieneCaracteresDeControl(destino)) return DESTINO_POR_DEFECTO;
  try {
    const url = new URL(destino, window.location.origin);
    if (url.origin !== window.location.origin || url.pathname === '/login') return DESTINO_POR_DEFECTO;
  } catch {
    return DESTINO_POR_DEFECTO;
  }
  return destino;
}

export default function LoginForm() {
  const [mode, setMode] = useState<'login' | 'register'>('login');
  const [nombre, setNombre] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [submitError, setSubmitError] = useState<string | null>(null);

  const login = useAuthStore((s) => s.login);
  const register = useAuthStore((s) => s.register);
  const loading = useAuthStore((s) => s.loading);
  const navigate = useNavigate();
  const estado = useLocation().state as EstadoLogin | null;
  const [avisoVencida, setAvisoVencida] = useState(Boolean(estado?.sesionVencida));

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    setSubmitError(null);
    setAvisoVencida(false);
    try {
      if (mode === 'login') {
        await login(email, password);
      } else {
        await register(nombre, email, password);
      }
    } catch (err) {
      if (isAxiosError(err) && err.response?.status === 429) {
        setSubmitError('Demasiados intentos. Esperá unos minutos y volvé a intentar.');
        return;
      }
      setSubmitError(
        mode === 'login'
          ? 'Email o contraseña incorrectos.'
          : // 400/409 traen el motivo (nombre o contraseña demasiado largos, email ya registrado, etc.).
            mensajeDeError(err, 'No se pudo crear la cuenta. Intenta nuevamente.'),
      );
      return;
    }
    // Fuera del try: un error al navegar no debe mostrarse como credenciales incorrectas.
    navigate(destinoTrasLogin(estado), { replace: true });
  }

  const tabClass = (activo: boolean) =>
    `flex-1 px-3 sm:px-6 py-3 rounded-pill text-label font-bold whitespace-nowrap transition-colors ${
      activo ? 'bg-white text-bosque shadow-card' : 'text-musgo hover:text-bosque'
    }`;

  return (
    <div className="w-full max-w-md mx-auto card p-6 sm:p-8 shadow-card">
      <div className="flex mb-8 rounded-pill bg-menta p-1" role="tablist" aria-label="Acceso">
        <button type="button" role="tab" aria-selected={mode === 'login'} className={tabClass(mode === 'login')} onClick={() => setMode('login')}>
          Iniciar sesión
        </button>
        <button type="button" role="tab" aria-selected={mode === 'register'} className={tabClass(mode === 'register')} onClick={() => setMode('register')}>
          Crear cuenta
        </button>
      </div>

      {avisoVencida && (
        <p role="status" className="text-body-sm text-bosque bg-menta rounded-sm px-4 py-3 mb-5">
          Tu sesión venció. Iniciá sesión de nuevo.
        </p>
      )}

      <form onSubmit={handleSubmit} className="flex flex-col gap-5">
        {mode === 'register' && (
          <div>
            <label htmlFor="nombre" className="form-label">
              Nombre
            </label>
            <input
              id="nombre"
              type="text"
              required
              maxLength={255}
              className="form-input"
              value={nombre}
              onChange={(e) => setNombre(e.target.value)}
              placeholder="Tu nombre"
            />
          </div>
        )}

        <div>
          <label htmlFor="email" className="form-label">
            Email
          </label>
          <input
            id="email"
            type="email"
            required
            className="form-input"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            placeholder="tu@email.com"
          />
        </div>

        <div>
          <label htmlFor="password" className="form-label">
            Contraseña
          </label>
          <input
            id="password"
            type="password"
            required
            minLength={6}
            // Solo al crear la cuenta (bcrypt usa hasta 72 bytes): limitarlo en el login dejaría
            // afuera a quien ya tenga una contraseña más larga.
            maxLength={mode === 'register' ? 72 : undefined}
            className="form-input"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            placeholder="••••••••"
            aria-describedby="password-ayuda"
          />
          <p id="password-ayuda" className="form-help">
            {mode === 'register' ? 'Entre 6 y 72 caracteres' : 'Mínimo 6 caracteres'}
          </p>
        </div>

        {submitError && <p role="alert" className="text-body-sm text-error bg-error-suave rounded-sm px-4 py-3">{submitError}</p>}

        <button type="submit" className="btn-primary btn-lg w-full mt-1" disabled={loading}>
          {loading ? 'Enviando…' : mode === 'login' ? 'Iniciar sesión' : 'Crear cuenta'}
        </button>
      </form>
    </div>
  );
}
