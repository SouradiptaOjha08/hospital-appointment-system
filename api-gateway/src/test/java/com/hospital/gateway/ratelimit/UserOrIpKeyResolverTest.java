package com.hospital.gateway.ratelimit;

import org.junit.jupiter.api.Test;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;
import java.security.Principal;

import static org.assertj.core.api.Assertions.assertThat;

class UserOrIpKeyResolverTest {

    private final UserOrIpKeyResolver resolver = new UserOrIpKeyResolver();

    @Test
    void authenticatedRequestsAreCountedPerUser() {
        Principal principal = () -> "42";
        ServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/doctors"))
                .mutate().principal(Mono.just(principal)).build();

        assertThat(resolver.resolve(exchange).block()).isEqualTo("user:42");
    }

    @Test
    void anonymousRequestsUseTheIpAddedByTheIngressNotTheClientSuppliedOne() {
        // "6.6.6.6" was typed by the client; "10.0.0.5" was appended by the trusted ingress
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.post("/api/auth/login")
                .header("X-Forwarded-For", "6.6.6.6, 10.0.0.5"));

        assertThat(resolver.resolve(exchange).block()).isEqualTo("ip:10.0.0.5");
    }

    @Test
    void fallsBackToTheSocketAddressWithoutProxyHeaders() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.post("/api/auth/login")
                .remoteAddress(new InetSocketAddress("192.168.1.9", 5555)));

        assertThat(resolver.resolve(exchange).block()).isEqualTo("ip:192.168.1.9");
    }

    @Test
    void unknownClientStillGetsAKey() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.post("/api/auth/login"));

        assertThat(resolver.resolve(exchange).block()).isEqualTo("ip:unknown");
    }
}
