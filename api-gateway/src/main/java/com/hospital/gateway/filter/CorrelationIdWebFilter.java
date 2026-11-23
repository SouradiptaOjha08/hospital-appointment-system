package com.hospital.gateway.filter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Starts the correlation ID for every request entering the system.
 * <ol>
 *   <li>Keeps a valid incoming X-Correlation-Id, otherwise generates a UUID.</li>
 *   <li>Adds it to the request forwarded to the service (services put it in their logs).</li>
 *   <li>Returns it to the client, so a user can quote it in a support ticket.</li>
 *   <li>Writes one access-log line per request.</li>
 * </ol>
 * It is a WebFilter (not a gateway GlobalFilter) so it runs BEFORE Spring Security and
 * even 401 responses carry the ID.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdWebFilter implements WebFilter {

    public static final String HEADER = "X-Correlation-Id";

    private static final Logger log = LoggerFactory.getLogger(CorrelationIdWebFilter.class);
    private static final Pattern VALID = Pattern.compile("[A-Za-z0-9-]{1,64}");

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String incoming = exchange.getRequest().getHeaders().getFirst(HEADER);
        String correlationId = incoming != null && VALID.matcher(incoming).matches()
                ? incoming
                : UUID.randomUUID().toString();

        ServerHttpRequest request = exchange.getRequest().mutate()
                .headers(h -> h.set(HEADER, correlationId))
                .build();
        // beforeCommit + set(): overwrites the copy echoed by the downstream service, so the
        // client sees exactly one value.
        exchange.getResponse().beforeCommit(() -> {
            exchange.getResponse().getHeaders().set(HEADER, correlationId);
            return Mono.empty();
        });

        long start = System.nanoTime();
        return chain.filter(exchange.mutate().request(request).build())
                .doFinally(signal -> log.info("{} {} -> {} in {} ms correlationId={}",
                        request.getMethod(), request.getPath().value(),
                        exchange.getResponse().getStatusCode(),
                        (System.nanoTime() - start) / 1_000_000, correlationId));
    }
}
