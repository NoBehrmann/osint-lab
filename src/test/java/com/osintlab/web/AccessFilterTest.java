package com.osintlab.web;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccessFilterTest {

    private static final AccessFilter OPEN = new AccessFilter("127.0.0.1", "osint", "", true);
    private static final AccessFilter LOGIN = new AccessFilter("0.0.0.0", "osint", "s3cret", true);

    private static MockHttpServletResponse send(AccessFilter filter, String method, String uri, Map<String, String> headers)
            throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        headers.forEach(request::addHeader);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);
        if (chain.getRequest() != null) response.setStatus(200); // reached the app
        return response;
    }

    private static String basic(String user, String password) {
        return "Basic " + Base64.getEncoder().encodeToString((user + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void refusesToStartOnANetworkAddressWithoutAPassword() {
        assertThatThrownBy(() -> new AccessFilter("0.0.0.0", "osint", "", true)).hasMessageContaining("no password");
        assertThatThrownBy(() -> new AccessFilter("", "osint", "", true)).hasMessageContaining("all addresses");
    }

    @Test
    void startsWithoutAPasswordWhenLocalOrExplicitlyAllowed() {
        new AccessFilter("127.0.0.1", "osint", "", true);
        new AccessFilter("localhost", "osint", "", true);
        new AccessFilter("0.0.0.0", "osint", "", false);
    }

    @Test
    void loginIsCheckedWhenAPasswordIsSet() throws Exception {
        MockHttpServletResponse none = send(LOGIN, "GET", "/", Map.of());
        assertThat(none.getStatus()).isEqualTo(401);
        assertThat(none.getHeader("WWW-Authenticate")).startsWith("Basic");

        assertThat(send(LOGIN, "GET", "/", Map.of("Authorization", basic("osint", "s3cret"))).getStatus()).isEqualTo(200);
        assertThat(send(LOGIN, "GET", "/", Map.of("Authorization", basic("osint", "wrong"))).getStatus()).isEqualTo(401);
        assertThat(send(LOGIN, "GET", "/", Map.of("Authorization", basic("admin", "s3cret"))).getStatus()).isEqualTo(401);
        assertThat(send(LOGIN, "GET", "/", Map.of("Authorization", "Basic not-base64!")).getStatus()).isEqualTo(401);
    }

    @Test
    void healthCheckNeedsNoLogin() throws Exception {
        assertThat(send(LOGIN, "GET", "/api/health", Map.of()).getStatus()).isEqualTo(200);
    }

    @Test
    void crossSiteWritesAreBlocked() throws Exception {
        String run = "/api/run/dns";
        assertThat(send(OPEN, "POST", run, Map.of("Sec-Fetch-Site", "cross-site")).getStatus()).isEqualTo(403);
        assertThat(send(OPEN, "DELETE", "/api/files/x", Map.of("Sec-Fetch-Site", "same-site")).getStatus()).isEqualTo(403);
        assertThat(send(OPEN, "POST", run, Map.of("Origin", "https://evil.example", "Host", "127.0.0.1:8080")).getStatus())
                .isEqualTo(403);
    }

    @Test
    void sameOriginRequestsAndReadsAreAllowed() throws Exception {
        String run = "/api/run/dns";
        assertThat(send(OPEN, "POST", run, Map.of("Sec-Fetch-Site", "same-origin")).getStatus()).isEqualTo(200);
        assertThat(send(OPEN, "POST", run, Map.of("Origin", "http://127.0.0.1:8080", "Host", "127.0.0.1:8080")).getStatus())
                .isEqualTo(200);
        assertThat(send(OPEN, "POST", run, Map.of()).getStatus()).isEqualTo(200); // curl, scripts
        assertThat(send(OPEN, "GET", "/api/tools", Map.of("Sec-Fetch-Site", "cross-site")).getStatus()).isEqualTo(200);
    }
}
