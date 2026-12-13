package com.ingsis.snippetManager.authentication.securityConfig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.v3.oas.models.OpenAPI;
import java.util.List;
import org.junit.jupiter.api.Test;

class OpenApiConfigTest {

    @Test
    void documentsTheBearerTokenAndARelativeServer() {
        OpenAPI api = new OpenApiConfig().openApi();

        assertEquals("../", api.getServers().get(0).getUrl());
        assertEquals(
                "bearer",
                api.getComponents().getSecuritySchemes().get(OpenApiConfig.BEARER).getScheme());
        assertTrue(api.getSecurity().get(0).containsKey(OpenApiConfig.BEARER));
        assertTrue(List.of(OpenApiConfig.PUBLIC_PATHS).contains("/swagger-ui/**"));
    }
}
