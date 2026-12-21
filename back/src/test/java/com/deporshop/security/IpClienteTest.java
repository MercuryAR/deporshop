package com.deporshop.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class IpClienteTest {

    private static MockHttpServletRequest request(String remoteAddr) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(remoteAddr);
        return request;
    }

    @Test
    void sinCabeceraConfigurada_ignoraXForwardedFor() {
        MockHttpServletRequest request = request("10.0.0.5");
        request.addHeader("X-Forwarded-For", "203.0.113.9");

        assertThat(new IpCliente("").resolver(request)).isEqualTo("10.0.0.5");
    }

    @Test
    void conCabeceraConfigurada_usaSuValor() {
        MockHttpServletRequest request = request("10.0.0.5");
        request.addHeader("CF-Connecting-IP", "198.51.100.20");

        assertThat(new IpCliente("CF-Connecting-IP").resolver(request)).isEqualTo("198.51.100.20");
    }

    @Test
    void conXForwardedFor_usaElUltimoValorYNoElQueMandaElCliente() {
        MockHttpServletRequest request = request("10.0.0.5");
        request.addHeader("X-Forwarded-For", "1.2.3.4, 198.51.100.20");

        assertThat(new IpCliente("X-Forwarded-For").resolver(request)).isEqualTo("198.51.100.20");
    }

    @Test
    void cabeceraAusenteOConBasura_vuelveALaConexion() {
        assertThat(new IpCliente("CF-Connecting-IP").resolver(request("10.0.0.5"))).isEqualTo("10.0.0.5");

        MockHttpServletRequest request = request("10.0.0.5");
        request.addHeader("CF-Connecting-IP", "<script>" + "x".repeat(500));
        assertThat(new IpCliente("CF-Connecting-IP").resolver(request)).isEqualTo("10.0.0.5");
    }
}
