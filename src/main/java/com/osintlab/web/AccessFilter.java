package com.osintlab.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Set;

/**
 * Guards every request:
 * <ul>
 *   <li>Login (HTTP Basic) when {@code osintlab.auth.password} is set. The app refuses to start
 *       on a non-loopback address without one, so it can't end up open on a network by accident,
 *       unless {@code osintlab.auth.required=false} says the port is only reachable locally anyway
 *       (Docker publishing it on 127.0.0.1).</li>
 *   <li>Cross-site protection: POST and DELETE requests sent by a browser from another site are
 *       rejected, so a web page you visit can't trigger lookups or uploads in the background.</li>
 * </ul>
 */
@Component
public class AccessFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(AccessFilter.class);
    private static final String HEALTH = "/api/health";
    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS");

    private final byte[] expected; // "user:password", or null when login is off

    public AccessFilter(@Value("${server.address:}") String address,
                        @Value("${osintlab.auth.username:osint}") String username,
                        @Value("${osintlab.auth.password:}") String password,
                        @Value("${osintlab.auth.required:true}") boolean required) {
        if (!password.isEmpty()) {
            expected = (username + ":" + password).getBytes(StandardCharsets.UTF_8);
        } else {
            expected = null;
            if (!isLoopback(address)) {
                String where = address.isBlank() ? "all addresses" : address;
                if (required) {
                    throw new IllegalStateException("OSINT Lab listens on " + where + " but no password is set. "
                            + "Set osintlab.auth.password (env OSINTLAB_AUTH_PASSWORD), or osintlab.auth.required=false "
                            + "if the port is only reachable from this machine.");
                }
                log.info("No login: listening on {}, which must only be reachable from this machine", where);
            }
        }
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (HEALTH.equals(request.getRequestURI())) {
            chain.doFilter(request, response);
            return;
        }
        if (expected != null && !authorized(request.getHeader("Authorization"))) {
            response.setHeader("WWW-Authenticate", "Basic realm=\"OSINT Lab\", charset=\"UTF-8\"");
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }
        if (!SAFE_METHODS.contains(request.getMethod()) && isCrossSite(request)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Cross-site request blocked");
            return;
        }
        chain.doFilter(request, response);
    }

    private boolean authorized(String header) {
        if (header == null || !header.regionMatches(true, 0, "Basic ", 0, 6)) return false;
        try {
            byte[] given = Base64.getDecoder().decode(header.substring(6).trim());
            return MessageDigest.isEqual(given, expected);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** Browsers send Sec-Fetch-Site (all current ones) or Origin; scripts like curl send neither. */
    private static boolean isCrossSite(HttpServletRequest request) {
        String site = request.getHeader("Sec-Fetch-Site");
        if (site != null) return !site.equals("same-origin") && !site.equals("none");
        String origin = request.getHeader("Origin");
        if (origin == null) return false;
        try {
            return !String.valueOf(URI.create(origin).getAuthority()).equalsIgnoreCase(request.getHeader("Host"));
        } catch (IllegalArgumentException e) {
            return true;
        }
    }

    private static boolean isLoopback(String address) {
        if (address.isBlank()) return false; // Spring's default: all addresses
        try {
            return InetAddress.getByName(address).isLoopbackAddress();
        } catch (UnknownHostException e) {
            return false;
        }
    }
}
