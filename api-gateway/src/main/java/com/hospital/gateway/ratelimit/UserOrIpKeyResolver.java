package com.hospital.gateway.ratelimit;

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.support.ipresolver.XForwardedRemoteAddressResolver;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;
import java.security.Principal;

/**
 * Decides WHO a request is counted against by the Redis rate limiter.
 * Logged-in users get their own bucket ("user:42"); anonymous calls (login, register)
 * are counted per client IP ("ip:203.0.113.7").
 * <p>
 * The IP is the last X-Forwarded-For entry, which the NGINX ingress itself appended
 * (maxTrustedIndex = 1). Earlier entries are client-supplied and could be faked to dodge the limit.
 */
@Component("userOrIpKeyResolver")
public class UserOrIpKeyResolver implements KeyResolver {

    private final XForwardedRemoteAddressResolver ipResolver = XForwardedRemoteAddressResolver.maxTrustedIndex(1);

    @Override
    public Mono<String> resolve(ServerWebExchange exchange) {
        return exchange.getPrincipal()
                .map(Principal::getName)
                .map(name -> "user:" + name)
                .switchIfEmpty(Mono.fromSupplier(() -> "ip:" + clientIp(exchange)));
    }

    private String clientIp(ServerWebExchange exchange) {
        InetSocketAddress address = ipResolver.resolve(exchange);
        if (address == null) {
            return "unknown";
        }
        return address.getAddress() != null ? address.getAddress().getHostAddress() : address.getHostString();
    }
}
