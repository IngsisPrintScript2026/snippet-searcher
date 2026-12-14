package com.ingsis.snippetManager.service.rule;

import com.ingsis.snippetManager.client.EngineClient;
import com.ingsis.snippetManager.dto.engine.request.SimpleRunSnippet;
import com.ingsis.snippetManager.dto.engine.response.ValidationResult;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.model.snippet.SupportedLanguage;
import com.ingsis.snippetManager.repository.snippet.SnippetRepository;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

@Service
public class ValidationService {

    private final EngineClient engineClient;
    private final SnippetRepository snippetRepository;

    public ValidationService(EngineClient engineClient, SnippetRepository snippetRepository) {
        this.engineClient = engineClient;
        this.snippetRepository = snippetRepository;
    }

    public ValidationResult validateSnippet(SimpleRunSnippet dto, Jwt token) {
        ResponseEntity<ValidationResult> result = engineClient.validate(dto, token.getTokenValue());
        if (!result.getStatusCode().is2xxSuccessful() || result.getBody() == null) {
            throw new IllegalArgumentException("Snippet validation failed");
        }
        return result.getBody();
    }

    public ValidationResult convertToSimpleSnippetRunAndValidate(UUID snippetId, Jwt jwt) {
        Snippet snippet =
                snippetRepository
                        .findById(snippetId)
                        .orElseThrow(() -> new RuntimeException("Test not found"));
        return validateSnippet(
                new SimpleRunSnippet(
                        snippetId,
                        SupportedLanguage.valueOf(snippet.getLanguage().toUpperCase()),
                        snippet.getVersion()),
                jwt);
    }
}
