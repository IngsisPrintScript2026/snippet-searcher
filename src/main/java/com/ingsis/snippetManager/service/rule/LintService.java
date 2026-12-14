package com.ingsis.snippetManager.service.rule;

import com.ingsis.snippetManager.client.EngineClient;
import com.ingsis.snippetManager.dto.engine.request.LintRequestDTO;
import com.ingsis.snippetManager.dto.engine.response.LintSupportedRules;
import com.ingsis.snippetManager.dto.engine.response.ValidationResult;
import com.ingsis.snippetManager.dto.event.request.LintRequestEvent;
import com.ingsis.snippetManager.mapper.Converter;
import com.ingsis.snippetManager.model.outbox.OutboxType;
import com.ingsis.snippetManager.model.permission.AuthorizationActions;
import com.ingsis.snippetManager.model.rule.RuleType;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.model.snippet.SnippetStatus;
import com.ingsis.snippetManager.model.snippet.SupportedLanguage;
import com.ingsis.snippetManager.repository.rule.RuleRepository;
import com.ingsis.snippetManager.repository.snippet.SnippetRepository;
import com.ingsis.snippetManager.service.outbox.OutboxService;
import com.ingsis.snippetManager.service.permission.SnippetAccess;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

@Service
public class LintService {

    private final RuleRepository ruleRepository;
    private final OutboxService outboxService;
    private final Converter converter;
    private final EngineClient engineClient;
    private final SnippetRepository snippetRepository;
    private final SnippetAccess access;

    public LintService(
            RuleRepository ruleRepository,
            OutboxService outboxService,
            Converter converter,
            EngineClient engineClient,
            SnippetRepository snippetRepository,
            SnippetAccess access) {
        this.ruleRepository = ruleRepository;
        this.outboxService = outboxService;
        this.converter = converter;
        this.engineClient = engineClient;
        this.snippetRepository = snippetRepository;
        this.access = access;
    }

    public void runLintRulesForUser(Jwt jwt) {
        for (UUID snippet : access.snippetsOf(jwt, AuthorizationActions.ALL)) {
            Snippet snippetToLint =
                    snippetRepository
                            .findById(snippet)
                            .orElseThrow(() -> new IllegalArgumentException("Snippet not found"));
            lintSnippet(snippetToLint, jwt);
        }
    }

    public void lintSnippet(Snippet snippetToLint, Jwt jwt) {
        lintSnippet(snippetToLint, SnippetAccess.ownerId(jwt));
    }

    public void lintSnippet(Snippet snippetToLint, String ownerId) {
        if (snippetToLint.getOwnerId() == null) {
            snippetToLint.setOwnerId(ownerId);
        }
        snippetToLint.setLintStatus(SnippetStatus.PENDING);
        snippetToLint.setLintViolations(List.of());
        snippetRepository.save(snippetToLint);
        LintSupportedRules lintRules = rulesOf(ownerId);
        outboxService.enqueue(
                OutboxType.LINT,
                snippetToLint.getId(),
                ownerId,
                eventId -> lintEvent(eventId, snippetToLint, ownerId, lintRules));
    }

    private LintSupportedRules rulesOf(String ownerId) {
        return converter.convertToLintRules(
                ruleRepository.findAllByOwnerIdAndType(ownerId, RuleType.LINT));
    }

    private static LintRequestEvent lintEvent(
            UUID eventId, Snippet snippet, String ownerId, LintSupportedRules rules) {
        return new LintRequestEvent(
                eventId,
                ownerId,
                snippet.getId(),
                languageOf(snippet),
                rules,
                snippet.getVersion());
    }

    private static SupportedLanguage languageOf(Snippet snippet) {
        return SupportedLanguage.valueOf(snippet.getLanguage().toUpperCase());
    }

    public ValidationResult analyzeSnippet(UUID snippetId, Jwt token) {
        Snippet snippet =
                snippetRepository
                        .findById(snippetId)
                        .orElseThrow(() -> new RuntimeException("Test not found"));
        LintRequestDTO dto =
                new LintRequestDTO(
                        snippetId,
                        languageOf(snippet),
                        snippet.getVersion(),
                        rulesOf(SnippetAccess.ownerId(token)));
        ResponseEntity<ValidationResult> result = engineClient.analyze(dto, token.getTokenValue());
        if (!result.getStatusCode().is2xxSuccessful() || result.getBody() == null) {
            throw new IllegalArgumentException("Snippet validation failed");
        }
        return result.getBody();
    }
}
