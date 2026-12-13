package com.ingsis.snippetManager.authentication.securityConfig;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger UI at /swagger-ui/index.html. The docs are public; calling an endpoint needs the Auth0
 * access token ("Authorize" button). The server URL is relative to the docs ("../"), so "Try it
 * out" hits /snippet-service/... behind the reverse proxy and / when the service runs on its own.
 */
@Configuration
public class OpenApiConfig {

    static final String[] PUBLIC_PATHS = {"/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html"};

    static final String BEARER = "bearer-jwt";

    @Bean
    public OpenAPI openApi() {
        return new OpenAPI()
                .info(
                        new Info()
                                .title("Snippet service")
                                .description(
                                        "Snippets, sharing, rules and tests of the Snippet"
                                                + " Searcher")
                                .version("v1"))
                .servers(List.of(new Server().url("../")))
                .components(
                        new Components()
                                .addSecuritySchemes(
                                        BEARER,
                                        new SecurityScheme()
                                                .type(SecurityScheme.Type.HTTP)
                                                .scheme("bearer")
                                                .bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER));
    }
}
