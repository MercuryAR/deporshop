package com.deporshop.security;

import com.deporshop.exception.DemasiadosIntentosException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

/**
 * Límite de intentos de login (por email y, si se habilita, por IP) y de registros por IP.
 *
 * Los contadores viven en memoria: la API corre en una sola instancia. Cada mapa tiene
 * un tope de entradas para que la memoria no crezca con emails o IPs distintos.
 *
 * Un contador vigente (bloqueado o con fallos dentro de la ventana) nunca se descarta para
 * hacer lugar: si se descartara, alcanzaría con probar miles de emails inventados para
 * borrar el bloqueo de una cuenta. Al llenarse el mapa se liberan solo los contadores
 * vencidos; si todos siguen vigentes, una clave nueva recibe 429 hasta que venza el primero
 * (falla cerrado). Llenar el mapa por defecto exige decenas de miles de intentos con bcrypt
 * dentro de la ventana, más de lo que la instancia procesa en ese tiempo.
 *
 * Cada intento se cuenta antes de verificar la contraseña, en la misma operación que
 * comprueba el bloqueo: varios requests en paralelo no pueden pasar todos antes de que
 * el primero sume su fallo. Un login correcto limpia el contador del email; el de la IP
 * no se descuenta, para que intercalar logins propios no habilite más intentos contra otras cuentas.
 */
@Component
public class LimiteIntentosAuth {

    private static final Logger log = LoggerFactory.getLogger(LimiteIntentosAuth.class);
    private static final int LARGO_MAXIMO_CLAVE = 320;

    private final Clock clock;
    private final int maxFallosEmail;
    private final int maxFallosIp;
    private final int maxRegistrosIp;
    private final long ventanaMs;
    private final long bloqueoMs;
    private final boolean porIp;
    private final int maxEntradas;

    private final Mapa loginPorEmail = new Mapa("login por email");
    private final Mapa loginPorIp = new Mapa("login por IP");
    private final Mapa registroPorIp = new Mapa("registro por IP");

    @Autowired
    public LimiteIntentosAuth(@Value("${app.auth.limite.max-fallos-email:5}") int maxFallosEmail,
                              @Value("${app.auth.limite.max-fallos-ip:20}") int maxFallosIp,
                              @Value("${app.auth.limite.max-registros-ip:10}") int maxRegistrosIp,
                              @Value("${app.auth.limite.ventana-minutos:15}") long ventanaMinutos,
                              @Value("${app.auth.limite.bloqueo-minutos:15}") long bloqueoMinutos,
                              @Value("${app.auth.limite.max-entradas:50000}") int maxEntradas,
                              @Value("${app.auth.limite.por-ip:false}") boolean porIp) {
        this(Clock.systemUTC(), maxFallosEmail, maxFallosIp, maxRegistrosIp,
            ventanaMinutos * 60_000, bloqueoMinutos * 60_000, maxEntradas, porIp);
    }

    LimiteIntentosAuth(Clock clock, int maxFallosEmail, int maxFallosIp, int maxRegistrosIp,
                       long ventanaMs, long bloqueoMs, int maxEntradas, boolean porIp) {
        this.clock = clock;
        this.maxFallosEmail = maxFallosEmail;
        this.maxFallosIp = maxFallosIp;
        this.maxRegistrosIp = maxRegistrosIp;
        this.ventanaMs = ventanaMs;
        this.bloqueoMs = bloqueoMs;
        this.porIp = porIp;
        this.maxEntradas = maxEntradas;
    }

    /** Cuenta un intento de login; lanza DemasiadosIntentosException si el email o la IP están bloqueados. */
    public synchronized void registrarIntentoLogin(String email, String ip) {
        long ahora = clock.millis();
        Contador porEmail = loginPorEmail.obtener(normalizarEmail(email), ahora);
        Contador deIp = porIp && ip != null ? loginPorIp.obtener(ip, ahora) : null;

        long esperaMs = Math.max(porEmail.esperaMs(ahora), deIp == null ? 0 : deIp.esperaMs(ahora));
        if (esperaMs > 0) {
            throw new DemasiadosIntentosException(segundos(esperaMs));
        }

        if (porEmail.sumar(maxFallosEmail, ahora)) {
            log.warn("Login bloqueado temporalmente para un email por exceso de intentos fallidos");
        }
        if (deIp != null && deIp.sumar(maxFallosIp, ahora)) {
            log.warn("Login bloqueado temporalmente para una IP por exceso de intentos fallidos");
        }
    }

    /** El login fue correcto: limpia el contador del email. El de la IP no cambia. */
    public synchronized void loginExitoso(String email, String ip) {
        loginPorEmail.contadores.remove(normalizarEmail(email));
    }

    /** Cuenta un registro desde la IP; sin límite por IP habilitado no hace nada. */
    public synchronized void registrarIntentoRegistro(String ip) {
        if (!porIp || ip == null) {
            return;
        }
        long ahora = clock.millis();
        Contador deIp = registroPorIp.obtener(ip, ahora);
        long esperaMs = deIp.esperaMs(ahora);
        if (esperaMs > 0) {
            throw new DemasiadosIntentosException(segundos(esperaMs));
        }
        if (deIp.sumar(maxRegistrosIp, ahora)) {
            log.warn("Registro bloqueado temporalmente para una IP por exceso de cuentas nuevas");
        }
    }

    synchronized int entradas() {
        return loginPorEmail.contadores.size() + loginPorIp.contadores.size() + registroPorIp.contadores.size();
    }

    static String normalizarEmail(String email) {
        String normalizado = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        return normalizado.length() > LARGO_MAXIMO_CLAVE ? normalizado.substring(0, LARGO_MAXIMO_CLAVE) : normalizado;
    }

    private static long segundos(long ms) {
        return Math.max(1, (ms + 999) / 1000);
    }

    /** Contadores de un tipo, con tope de entradas que nunca descarta uno vigente. */
    private final class Mapa {
        private final String nombre;
        private final Map<String, Contador> contadores = new HashMap<>();
        /** Antes de este momento no vence ningún contador: no tiene sentido volver a recorrer el mapa. */
        private long proximoVencimiento;

        private Mapa(String nombre) {
            this.nombre = nombre;
        }

        /** Contador de la clave; lo crea si hay lugar. Con el mapa lleno de contadores vigentes lanza 429. */
        private Contador obtener(String clave, long ahora) {
            Contador contador = contadores.get(clave);
            if (contador != null) {
                return contador;
            }
            if (contadores.size() >= maxEntradas && !liberarVencidos(ahora)) {
                throw new DemasiadosIntentosException(segundos(proximoVencimiento - ahora));
            }
            contador = new Contador(ahora);
            contadores.put(clave, contador);
            return contador;
        }

        private boolean liberarVencidos(long ahora) {
            if (ahora < proximoVencimiento) {
                return false;
            }
            long siguiente = Long.MAX_VALUE;
            Iterator<Contador> it = contadores.values().iterator();
            while (it.hasNext()) {
                long vence = it.next().venceEn();
                if (vence <= ahora) {
                    it.remove();
                } else {
                    siguiente = Math.min(siguiente, vence);
                }
            }
            proximoVencimiento = siguiente;
            if (contadores.size() >= maxEntradas) {
                log.warn("Contadores de {} llenos de entradas vigentes: las claves nuevas esperan hasta que venza alguna", nombre);
                return false;
            }
            return true;
        }
    }

    private final class Contador {
        private int intentos;
        private long inicioVentana;
        private long bloqueadoHasta;

        private Contador(long ahora) {
            this.inicioVentana = ahora;
        }

        /** Milisegundos que faltan para que termine el bloqueo, o 0. Reinicia el contador si la ventana o el bloqueo vencieron. */
        private long esperaMs(long ahora) {
            if (bloqueadoHasta > ahora) {
                return bloqueadoHasta - ahora;
            }
            if (bloqueadoHasta != 0 || ahora - inicioVentana >= ventanaMs) {
                intentos = 0;
                inicioVentana = ahora;
                bloqueadoHasta = 0;
            }
            return 0;
        }

        /** Suma un intento; devuelve true si con este se alcanzó el tope y empieza el bloqueo. */
        private boolean sumar(int maximo, long ahora) {
            intentos++;
            if (intentos >= maximo && bloqueadoHasta == 0) {
                bloqueadoHasta = ahora + bloqueoMs;
                return true;
            }
            return false;
        }

        /** Momento desde el que este contador ya no limita nada y se puede descartar. */
        private long venceEn() {
            return bloqueadoHasta != 0 ? bloqueadoHasta : inicioVentana + ventanaMs;
        }
    }
}
