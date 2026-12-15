package com.ingsis.snippetManager.service.rule;

import com.ingsis.snippetManager.client.EngineClient;
import com.ingsis.snippetManager.dto.engine.request.SimpleRunSnippet;
import com.ingsis.snippetManager.dto.engine.response.ValidationResult;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

@Service
public class ValidationService {

    private final EngineClient engineClient;

    public ValidationService(EngineClient engineClient) {
        this.engineClient = engineClient;
    }

    public ValidationResult validateSnippet(SimpleRunSnippet dto, Jwt token) {
        ResponseEntity<ValidationResult> result = engineClient.validate(dto, token.getTokenValue());
        if (!result.getStatusCode().is2xxSuccessful() || result.getBody() == null) {
            throw new IllegalArgumentException("Snippet validation failed");
        }
        return result.getBody();
    }
}
