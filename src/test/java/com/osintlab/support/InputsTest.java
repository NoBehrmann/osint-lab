package com.osintlab.support;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InputsTest {

    @Test
    void domainIsNormalised() {
        assertThat(Inputs.domain("example.com")).isEqualTo("example.com");
        assertThat(Inputs.domain("https://user@Example.COM:8443/path?q=1")).isEqualTo("example.com");
        assertThat(Inputs.domain("*.example.com.")).isEqualTo("example.com");
        assertThat(Inputs.domain("b\u00fccher.de")).isEqualTo("xn--bcher-kva.de");
    }

    /** Anything that could be read as a command-line option or shell syntax must be rejected. */
    @ParameterizedTest
    @ValueSource(strings = {"-rf", "--help", "example.com;rm -rf /", "$(whoami).com", "a b.com", "localhost", "exa_mple.com"})
    void badDomainsAreRejected(String input) {
        assertThatThrownBy(() -> Inputs.domain(input)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void ipAddresses() {
        assertThat(Inputs.isIp("8.8.8.8")).isTrue();
        assertThat(Inputs.isIp("2606:4700::1111")).isTrue();
        assertThat(Inputs.isIp("256.1.1.1")).isFalse();
        assertThat(Inputs.isIp("example.com")).isFalse();
        assertThat(Inputs.isPublicIp("8.8.8.8")).isTrue();
        assertThat(Inputs.isPublicIp("192.168.1.1")).isFalse();
        assertThat(Inputs.isPublicIp("100.64.0.1")).isFalse();
        assertThat(Inputs.isPublicIp("203.0.113.5")).isFalse();
        assertThat(Inputs.isPublicIp("fd00::1")).isFalse();
    }

    @Test
    void usernames() {
        assertThat(Inputs.username("@john_doe")).isEqualTo("john_doe");
        assertThat(Inputs.username("john.doe-99")).isEqualTo("john.doe-99");
    }

    @ParameterizedTest
    @ValueSource(strings = {"-john", "--version", ".john", "john doe", "john;ls", "$(id)"})
    void badUsernamesAreRejected(String input) {
        assertThatThrownBy(() -> Inputs.username(input)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void usernamesAreAtMost40Characters() {
        assertThat(Inputs.username("a".repeat(40))).hasSize(40);
        assertThatThrownBy(() -> Inputs.username("a".repeat(41))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void emails() {
        assertThat(Inputs.email("John.Doe@Example.com")).isEqualTo("john.doe@example.com");
        assertThatThrownBy(() -> Inputs.email("-x@example.com")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Inputs.email("no-at-sign")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void phoneNumbersKeepOnlyDigitsAndPlus() {
        assertThat(Inputs.phone("+49 (151) 123-45678")).isEqualTo("+4915112345678");
        assertThat(Inputs.phone("0151 12345678")).isEqualTo("015112345678");
        assertThatThrownBy(() -> Inputs.phone("12345")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Inputs.phone("+49 151 abc")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void urlsOnlyHttpAndHttps() {
        assertThat(Inputs.url("example.com/page").toString()).isEqualTo("https://example.com/page");
        assertThatThrownBy(() -> Inputs.url("file:///etc/passwd")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Inputs.url("ftp://example.com")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void companies() {
        assertThat(Inputs.company("Acme  Corp (Europe) GmbH")).isEqualTo("Acme Corp (Europe) GmbH");
        assertThatThrownBy(() -> Inputs.company("-Acme")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Inputs.company("Acme; rm")).isInstanceOf(IllegalArgumentException.class);
    }
}
