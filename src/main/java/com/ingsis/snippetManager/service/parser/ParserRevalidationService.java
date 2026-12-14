package com.ingsis.snippetManager.service.parser;

import com.ingsis.snippetManager.model.outbox.OutboxEvent;
import com.ingsis.snippetManager.model.parser.ParserVersionState;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.repository.outbox.OutboxRepository;
import com.ingsis.snippetManager.repository.parser.ParserVersionStateRepository;
import com.ingsis.snippetManager.repository.snippet.SnippetRepository;
import com.ingsis.snippetManager.service.rule.LintService;
import com.ingsis.snippetManager.service.test.TestRunService;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ParserRevalidationService {

    private static final Logger logger = LoggerFactory.getLogger(ParserRevalidationService.class);

    private final ParserVersionStateRepository stateRepository;
    private final SnippetRepository snippetRepository;
    private final OutboxRepository outboxRepository;
    private final LintService lintService;
    private final TestRunService testRunService;

    public ParserRevalidationService(
            ParserVersionStateRepository stateRepository,
            SnippetRepository snippetRepository,
            OutboxRepository outboxRepository,
            LintService lintService,
            TestRunService testRunService) {
        this.stateRepository = stateRepository;
        this.snippetRepository = snippetRepository;
        this.outboxRepository = outboxRepository;
        this.lintService = lintService;
        this.testRunService = testRunService;
    }

    @Transactional
    public int revalidateIfChanged(String language, String currentVersion) {
        if (currentVersion == null || currentVersion.isBlank()) {
            return 0;
        }
        Optional<ParserVersionState> known = stateRepository.findById(language);
        if (known.isEmpty()) {
            register(language, currentVersion);
            return 0;
        }
        ParserVersionState state = known.get();
        if (currentVersion.equals(state.getVersion())) {
            return 0;
        }
        return upgrade(state, language, currentVersion);
    }

    private int upgrade(ParserVersionState state, String language, String version) {
        int sent = revalidateAll(language);
        logger.info(
                "Parser of {} changed to {}: {} snippets sent to revalidate",
                language,
                version,
                sent);
        state.setVersion(version);
        stateRepository.save(state);
        return sent;
    }

    private void register(String language, String version) {
        stateRepository.save(new ParserVersionState(language, version));
        logger.info("Parser version of {} registered: {}", language, version);
    }

    private int revalidateAll(String language) {
        int sent = 0;
        for (Snippet snippet : snippetRepository.findAll()) {
            if (!language.equalsIgnoreCase(snippet.getLanguage())) {
                continue;
            }
            Optional<String> owner = ownerOf(snippet);
            if (owner.isEmpty()) {
                logger.warn(
                        "Snippet({}) skipped in the revalidation: owner unknown", snippet.getId());
                continue;
            }
            lintService.lintSnippet(snippet, owner.get());
            testRunService.runAllTestsForSnippet(snippet.getId(), owner.get());
            sent++;
        }
        return sent;
    }

    private Optional<String> ownerOf(Snippet snippet) {
        if (snippet.getOwnerId() != null) {
            return Optional.of(snippet.getOwnerId());
        }
        return outboxRepository
                .findFirstBySnippetIdOrderByCreatedAtDesc(snippet.getId())
                .map(OutboxEvent::getOwnerId);
    }
}
