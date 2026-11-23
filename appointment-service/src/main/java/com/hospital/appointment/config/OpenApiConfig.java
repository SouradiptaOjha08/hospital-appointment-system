package com.hospital.appointment.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * OpenAPI document metadata. springdoc builds the endpoint list from the controllers.
 * <ul>
 *   <li>Server "/" (relative): "Try it out" calls the host that served the page, i.e. the gateway
 *       when viewed through it (same origin, no CORS), or this service when opened directly.</li>
 *   <li>The "bearer-jwt" scheme adds the Authorize button: paste the accessToken from login.</li>
 * </ul>
 */
@Configuration
public class OpenApiConfig {

    public static final String BEARER = "bearer-jwt";

    @Bean
    OpenAPI openApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Appointment Service API")
                        .version("v1")
                        .description("Book, list, cancel, reschedule and complete appointments. Send an Idempotency-Key header when booking."))
                .servers(List.of(new Server().url("/").description("The host serving this page")))
                .components(new Components().addSecuritySchemes(BEARER, new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")
                        .description("Access token from POST /api/auth/login")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER));
    }
}
