package com.deporshop.security;

import com.deporshop.exception.DemasiadosIntentosException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatCode;

class LimiteIntentosAuthTest {

    private static final long MINUTO = 60_000;

    /** Reloj que avanza a mano. */
    private static final class RelojManual extends Clock {
        private Instant ahora = Instant.parse("2026-01-01T00:00:00Z");

        void avanzar(Duration d) {
            ahora = ahora.plus(d);
        }

        @Override
        public Instant instant() {
            return ahora;
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }
    }

    private static LimiteIntentosAuth limite(RelojManual reloj, int maxEntradas) {
        return new LimiteIntentosAuth(reloj, 5, 20, 10, 15 * MINUTO, 15 * MINUTO, maxEntradas, true);
    }

    @Test
    void elBloqueoVenceYElContadorVuelveACero() {
        RelojManual reloj = new RelojManual();
        LimiteIntentosAuth limite = limite(reloj, 100);
        for (int i = 0; i < 5; i++) {
            limite.registrarIntentoLogin("ana@example.com", "10.0.0.1");
        }
        assertThatThrownBy(() -> limite.registrarIntentoLogin("ana@example.com", "10.0.0.1"))
            .isInstanceOfSatisfying(DemasiadosIntentosException.class,
                e -> assertThat(e.getSegundosEspera()).isEqualTo(15 * 60));

        reloj.avanzar(Duration.ofMinutes(10));
        assertThatThrownBy(() -> limite.registrarIntentoLogin("ana@example.com", "10.0.0.1"))
            .isInstanceOfSatisfying(DemasiadosIntentosException.class,
                e -> assertThat(e.getSegundosEspera()).isEqualTo(5 * 60));

        reloj.avanzar(Duration.ofMinutes(5));
        for (int i = 0; i < 5; i++) {
            limite.registrarIntentoLogin("ana@example.com", "10.0.0.1");
        }
        assertThatThrownBy(() -> limite.registrarIntentoLogin("ana@example.com", "10.0.0.1"))
            .isInstanceOf(DemasiadosIntentosException.class);
    }

    @Test
    void fallosEspaciadosMasQueLaVentana_noBloquean() {
        RelojManual reloj = new RelojManual();
        LimiteIntentosAuth limite = limite(reloj, 100);
        for (int i = 0; i < 20; i++) {
            assertThatCode(() -> limite.registrarIntentoLogin("ana@example.com", "10.0.0.1")).doesNotThrowAnyException();
            if (i % 4 == 3) {
                reloj.avanzar(Duration.ofMinutes(16));
            }
        }
    }

    @Test
    void laMemoriaQuedaAcotadaConMuchosEmailsEIpsDistintos() {
        LimiteIntentosAuth limite = limite(new RelojManual(), 50);
        for (int i = 0; i < 5_000; i++) {
            try {
                limite.registrarIntentoLogin("email-" + i + "@example.com", "10.0." + (i / 250) + "." + (i % 250));
            } catch (DemasiadosIntentosException ignorado) {
                // mapa lleno
            }
            try {
                limite.registrarIntentoRegistro("10.1." + (i / 250) + "." + (i % 250));
            } catch (DemasiadosIntentosException ignorado) {
                // mapa lleno
            }
        }
        assertThat(limite.entradas()).isLessThanOrEqualTo(150);
    }

    @Test
    void unBloqueoVigenteSobreviveAlLlenadoDelMapa_yLaMemoriaSigueAcotada() {
        RelojManual reloj = new RelojManual();
        LimiteIntentosAuth limite = limite(reloj, 50);
        for (int i = 0; i < 5; i++) {
            limite.registrarIntentoLogin("victima@example.com", null);
        }

        for (int i = 0; i < 2_000; i++) {
            try {
                limite.registrarIntentoLogin("relleno-" + i + "@example.com", null);
            } catch (DemasiadosIntentosException ignorado) {
                // Con el mapa lleno de contadores vigentes, los emails nuevos esperan.
            }
        }

        assertThatThrownBy(() -> limite.registrarIntentoLogin("victima@example.com", null))
            .isInstanceOf(DemasiadosIntentosException.class);
        assertThatThrownBy(() -> limite.registrarIntentoLogin("VICTIMA@example.com ", null))
            .isInstanceOf(DemasiadosIntentosException.class);
        assertThat(limite.entradas()).isLessThanOrEqualTo(50);
    }

    @Test
    void unContadorConFallosDentroDeLaVentana_tampocoSeDesalojaPorRelleno() {
        LimiteIntentosAuth limite = limite(new RelojManual(), 50);
        for (int i = 0; i < 4; i++) {
            limite.registrarIntentoLogin("victima@example.com", null);
        }
        for (int i = 0; i < 2_000; i++) {
            try {
                limite.registrarIntentoLogin("relleno-" + i + "@example.com", null);
            } catch (DemasiadosIntentosException ignorado) {
                // esperado con el mapa lleno
            }
        }
        // El quinto intento entra y el sexto ya está bloqueado: los cuatro fallos previos no se perdieron.
        limite.registrarIntentoLogin("victima@example.com", null);
        assertThatThrownBy(() -> limite.registrarIntentoLogin("victima@example.com", null))
            .isInstanceOf(DemasiadosIntentosException.class);
    }

    @Test
    void conElMapaLleno_lasEntradasVencidasSeLiberanYEntranEmailsNuevos() {
        RelojManual reloj = new RelojManual();
        LimiteIntentosAuth limite = limite(reloj, 50);
        for (int i = 0; i < 50; i++) {
            limite.registrarIntentoLogin("viejo-" + i + "@example.com", null);
        }
        assertThatThrownBy(() -> limite.registrarIntentoLogin("nuevo@example.com", null))
            .isInstanceOf(DemasiadosIntentosException.class);

        reloj.avanzar(Duration.ofMinutes(16));
        assertThatCode(() -> limite.registrarIntentoLogin("nuevo@example.com", null)).doesNotThrowAnyException();
        assertThat(limite.entradas()).isLessThanOrEqualTo(50);
    }

    @Test
    void unLoginCorrecto_noDescuentaElContadorDeLaIp() {
        LimiteIntentosAuth limite = new LimiteIntentosAuth(new RelojManual(), 5, 3, 10, 15 * MINUTO, 15 * MINUTO, 100, true);
        limite.registrarIntentoLogin("otro-1@example.com", "10.0.0.1");
        limite.registrarIntentoLogin("propia@example.com", "10.0.0.1");
        limite.loginExitoso("propia@example.com", "10.0.0.1");
        limite.registrarIntentoLogin("otro-2@example.com", "10.0.0.1");

        assertThatThrownBy(() -> limite.registrarIntentoLogin("otro-3@example.com", "10.0.0.1"))
            .isInstanceOf(DemasiadosIntentosException.class);
    }

    @Test
    void sinLimitePorIp_laIpSeIgnora() {
        LimiteIntentosAuth limite = new LimiteIntentosAuth(new RelojManual(), 5, 2, 1, 15 * MINUTO, 15 * MINUTO, 100, false);
        for (int i = 0; i < 10; i++) {
            limite.registrarIntentoLogin("email-" + i + "@example.com", "10.0.0.1");
            limite.registrarIntentoRegistro("10.0.0.1");
        }
        assertThat(limite.entradas()).isEqualTo(10);
    }

    @Test
    void normalizarEmail_recortaYPasaAMinusculas() {
        assertThat(LimiteIntentosAuth.normalizarEmail("  Ana@Example.COM ")).isEqualTo("ana@example.com");
        assertThat(LimiteIntentosAuth.normalizarEmail("a".repeat(5_000))).hasSize(320);
    }
}
