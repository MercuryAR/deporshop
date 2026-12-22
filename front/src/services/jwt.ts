/*
 * Lectura del payload del JWT del lado del cliente. La firma no se verifica acá: estos datos solo
 * guían la interfaz (mostrar la sesión, decidir un reintento) y la API sigue siendo la que decide.
 * Sin imports a propósito: lo usa authStore al hidratarse, antes de que cargue services/api.
 */

interface ClaimsLeidos {
  sub?: unknown;
  uid?: unknown;
  exp?: unknown;
}

function leerClaims(token: string): ClaimsLeidos | null {
  try {
    const base64 = token.split('.')[1]?.replace(/-/g, '+').replace(/_/g, '/');
    if (!base64) return null;
    const claims: unknown = JSON.parse(atob(base64.padEnd(Math.ceil(base64.length / 4) * 4, '=')));
    return claims && typeof claims === 'object' ? (claims as ClaimsLeidos) : null;
  } catch {
    return null;
  }
}

/**
 * true si el `exp` del token ya pasó. Si el token no se puede leer devuelve false y queda en
 * manos de la API.
 */
export function tokenVencido(token: string, ahora = Date.now()): boolean {
  const exp = leerClaims(token)?.exp;
  return typeof exp === 'number' && exp * 1000 <= ahora;
}

/**
 * true si los dos tokens son de la misma cuenta: mismo `uid` (aleatorio por cuenta, lo genera el
 * back al registrarse) y mismo `sub` (email, sin distinguir mayúsculas). No alcanza con el id
 * numérico ni con el email: tras un redeploy la base se recrea, los ids vuelven a empezar y el
 * mismo email puede registrarlo otra persona. Si falta algún dato, se toma como otra cuenta.
 */
export function mismaCuenta(tokenA: string, tokenB: string): boolean {
  const a = leerClaims(tokenA);
  const b = leerClaims(tokenB);
  const email = (c: ClaimsLeidos | null) => (typeof c?.sub === 'string' ? c.sub.trim().toLowerCase() : '');
  return (
    typeof a?.uid === 'string' && a.uid !== '' && a.uid === b?.uid &&
    email(a) !== '' && email(a) === email(b)
  );
}
