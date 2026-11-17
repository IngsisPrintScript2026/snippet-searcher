package com.ingsis.snippetManager.parserversion;

import com.ingsis.snippetManager.intermediate.rules.RuleService;
import com.ingsis.snippetManager.intermediate.test.TestingService;
import com.ingsis.snippetManager.outbox.OutboxEvent;
import com.ingsis.snippetManager.outbox.OutboxRepository;
import com.ingsis.snippetManager.snippet.Snippet;
import com.ingsis.snippetManager.snippet.SnippetRepo;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "With every new version of the language parser, all the snippets must be re-evaluated and
 * validated."
 *
 * <p>The engine announces the parser version it runs. When it differs from the one the snippets
 * were last validated against, every snippet of that language is linted again (the lint parses it
 * first, so a snippet the new parser rejects ends up FAILED with the parser error) and its tests
 * are run again. The requests go through the outbox, so the batch is fault tolerant like the one of
 * a rule change (US #15).
 */
@Service
public class ParserRevalidationService {

    private static final Logger logger = LoggerFactory.getLogger(ParserRevalidationService.class);

    private final ParserVersionStateRepository stateRepository;
    private final SnippetRepo snippetRepo;
    private final OutboxRepository outboxRepository;
    private final RuleService ruleService;
    private final TestingService testingService;

    public ParserRevalidationService(
            ParserVersionStateRepository stateRepository,
            SnippetRepo snippetRepo,
            OutboxRepository outboxRepository,
            RuleService ruleService,
            TestingService testingService) {
        this.stateRepository = stateRepository;
        this.snippetRepo = snippetRepo;
        this.outboxRepository = outboxRepository;
        this.ruleService = ruleService;
        this.testingService = testingService;
    }

    /**
     * Returns how many snippets were sent to revalidate (0 if the version did not change). The
     * requests and the new version are stored in one transaction: if it fails halfway, the next run
     * starts over.
     */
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

    /** First version ever seen: the snippets were validated when they were saved. */
    private void register(String language, String version) {
        stateRepository.save(new ParserVersionState(language, version));
        logger.info("Parser version of {} registered: {}", language, version);
    }

    /** Relints and reruns the tests of every snippet of the language with a known owner. */
    private int revalidateAll(String language) {
        int sent = 0;
        for (Snippet snippet : snippetRepo.findAll()) {
            if (!language.equalsIgnoreCase(snippet.getLanguage())) {
                continue;
            }
            Optional<String> owner = ownerOf(snippet);
            if (owner.isEmpty()) {
                logger.warn(
                        "Snippet({}) skipped in the revalidation: owner unknown", snippet.getId());
                continue;
            }
            ruleService.lintSnippet(snippet, owner.get());
            testingService.runAllTestsForSnippet(snippet.getId(), owner.get());
            sent++;
        }
        return sent;
    }

    /**
     * Snippets created before the owner was stored take it from their last lint or format request.
     */
    private Optional<String> ownerOf(Snippet snippet) {
        if (snippet.getOwnerId() != null) {
            return Optional.of(snippet.getOwnerId());
        }
        return outboxRepository
                .findFirstBySnippetIdOrderByCreatedAtDesc(snippet.getId())
                .map(OutboxEvent::getOwnerId);
    }
}
