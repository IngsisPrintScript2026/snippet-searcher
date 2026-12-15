package com.ingsis.snippetManager.service.rule;

import com.ingsis.snippetManager.client.EngineClient;
import com.ingsis.snippetManager.dto.engine.request.FormatRequestDTO;
import com.ingsis.snippetManager.dto.engine.response.FormatterSupportedRules;
import com.ingsis.snippetManager.dto.event.request.FormatRequestEvent;
import com.ingsis.snippetManager.mapper.Converter;
import com.ingsis.snippetManager.model.outbox.OutboxType;
import com.ingsis.snippetManager.model.permission.AuthorizationActions;
import com.ingsis.snippetManager.model.rule.RuleType;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.model.snippet.SnippetFormatted;
import com.ingsis.snippetManager.model.snippet.SnippetStatus;
import com.ingsis.snippetManager.model.snippet.SupportedLanguage;
import com.ingsis.snippetManager.repository.rule.RuleRepository;
import com.ingsis.snippetManager.repository.snippet.SnippetFormattedRepository;
import com.ingsis.snippetManager.repository.snippet.SnippetRepository;
import com.ingsis.snippetManager.service.outbox.OutboxService;
import com.ingsis.snippetManager.service.permission.SnippetAccess;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

@Service
public class FormatService {

    private final RuleRepository ruleRepository;
    private final OutboxService outboxService;
    private final Converter converter;
    private final EngineClient engineClient;
    private final SnippetRepository snippetRepository;
    private final SnippetFormattedRepository snippetFormattedRepository;
    private final SnippetAccess access;

    public FormatService(
            RuleRepository ruleRepository,
            OutboxService outboxService,
            Converter converter,
            EngineClient engineClient,
            SnippetRepository snippetRepository,
            SnippetFormattedRepository snippetFormattedRepository,
            SnippetAccess access) {
        this.ruleRepository = ruleRepository;
        this.outboxService = outboxService;
        this.converter = converter;
        this.engineClient = engineClient;
        this.snippetRepository = snippetRepository;
        this.snippetFormattedRepository = snippetFormattedRepository;
        this.access = access;
    }

    public void runFormatRulesForUser(Jwt jwt) {
        String ownerId = SnippetAccess.ownerId(jwt);
        FormatterSupportedRules formatRules = rulesOf(ownerId);
        for (UUID snippet : access.snippetsOf(jwt, AuthorizationActions.ALL)) {
            enqueueFormat(snippet, ownerId, formatRules);
        }
    }

    public void formatInBackground(UUID snippetId, String ownerId) {
        enqueueFormat(snippetId, ownerId, rulesOf(ownerId));
    }

    private FormatterSupportedRules rulesOf(String ownerId) {
        return converter.convertToFormatterRules(
                ruleRepository.findAllByOwnerIdAndType(ownerId, RuleType.FORMATTING));
    }

    private void enqueueFormat(UUID snippet, String ownerId, FormatterSupportedRules formatRules) {
        Snippet snippetToFormat =
                snippetRepository
                        .findById(snippet)
                        .orElseThrow(() -> new IllegalArgumentException("Snippet not found"));
        FormatTarget target = new FormatTarget(formatSlotOf(snippet), formatRules);
        outboxService.enqueue(
                OutboxType.FORMAT,
                snippet,
                ownerId,
                eventId -> formatEvent(eventId, snippetToFormat, ownerId, target));
    }

    private record FormatTarget(UUID formatId, FormatterSupportedRules rules) {}

    private static FormatRequestEvent formatEvent(
            UUID eventId, Snippet snippet, String ownerId, FormatTarget target) {
        return new FormatRequestEvent(
                eventId,
                ownerId,
                snippet.getId(),
                target.formatId(),
                languageOf(snippet),
                snippet.getVersion(),
                target.rules());
    }

    private static SupportedLanguage languageOf(Snippet snippet) {
        return SupportedLanguage.valueOf(snippet.getLanguage().toUpperCase());
    }

    private UUID formatSlotOf(UUID snippet) {
        return snippetFormattedRepository
                .findByOriginalSnippetId(snippet)
                .map(SnippetFormatted::getFormattedSnippetId)
                .orElseGet(
                        () -> {
                            UUID newFormatId = UUID.randomUUID();
                            snippetFormattedRepository.save(
                                    new SnippetFormatted(snippet, newFormatId));
                            return newFormatId;
                        });
    }

    public SnippetStatus formatSnippet(UUID snippetId, Jwt token) {
        Snippet snippet =
                snippetRepository
                        .findById(snippetId)
                        .orElseThrow(() -> new RuntimeException("Snippet not found"));
        Optional<SnippetFormatted> existing =
                snippetFormattedRepository.findByOriginalSnippetId(snippetId);
        UUID formatId =
                existing.map(SnippetFormatted::getFormattedSnippetId).orElseGet(UUID::randomUUID);
        FormatRequestDTO dto = formatRequest(snippet, formatId, SnippetAccess.ownerId(token));
        if (!engineClient.format(dto, token.getTokenValue()).getStatusCode().is2xxSuccessful()) {
            return SnippetStatus.FAILED;
        }
        if (existing.isEmpty()) {
            snippetFormattedRepository.save(new SnippetFormatted(snippetId, formatId));
        }
        return SnippetStatus.PASSED;
    }

    private FormatRequestDTO formatRequest(Snippet snippet, UUID formatId, String ownerId) {
        return new FormatRequestDTO(
                snippet.getId(),
                formatId,
                snippet.getVersion(),
                languageOf(snippet),
                rulesOf(ownerId));
    }
}
