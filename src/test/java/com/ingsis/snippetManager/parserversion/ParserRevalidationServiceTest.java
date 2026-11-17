package com.ingsis.snippetManager.parserversion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.ingsis.snippetManager.intermediate.rules.RuleService;
import com.ingsis.snippetManager.intermediate.test.TestingService;
import com.ingsis.snippetManager.outbox.OutboxEvent;
import com.ingsis.snippetManager.outbox.OutboxRepository;
import com.ingsis.snippetManager.outbox.OutboxType;
import com.ingsis.snippetManager.snippet.Snippet;
import com.ingsis.snippetManager.snippet.SnippetRepo;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Every snippet is revalidated when the engine runs a new parser version. */
class ParserRevalidationServiceTest {

    private static final String LANGUAGE = "printscript";

    private final ParserVersionStateRepository states = mock(ParserVersionStateRepository.class);
    private final SnippetRepo snippets = mock(SnippetRepo.class);
    private final OutboxRepository outbox = mock(OutboxRepository.class);
    private final RuleService ruleService = mock(RuleService.class);
    private final TestingService testingService = mock(TestingService.class);

    private final ParserRevalidationService service =
            new ParserRevalidationService(states, snippets, outbox, ruleService, testingService);

    private static Snippet snippet(String language, String ownerId) {
        Snippet snippet = new Snippet(UUID.randomUUID(), "s", "", language, "1.0");
        snippet.setOwnerId(ownerId);
        return snippet;
    }

    @Test
    void firstVersionSeenIsRegisteredWithoutRevalidating() {
        when(states.findById(LANGUAGE)).thenReturn(Optional.empty());

        assertEquals(0, service.revalidateIfChanged(LANGUAGE, "1.2.5"));

        ArgumentCaptor<ParserVersionState> saved =
                ArgumentCaptor.forClass(ParserVersionState.class);
        verify(states).save(saved.capture());
        assertEquals("1.2.5", saved.getValue().getVersion());
        verifyNoInteractions(ruleService, testingService);
    }

    @Test
    void sameVersionDoesNothing() {
        when(states.findById(LANGUAGE))
                .thenReturn(Optional.of(new ParserVersionState(LANGUAGE, "1.2.5")));

        assertEquals(0, service.revalidateIfChanged(LANGUAGE, "1.2.5"));

        verify(states, never()).save(any());
        verifyNoInteractions(snippets, ruleService, testingService);
    }

    @Test
    void unknownVersionDoesNothing() {
        assertEquals(0, service.revalidateIfChanged(LANGUAGE, null));
        assertEquals(0, service.revalidateIfChanged(LANGUAGE, " "));

        verifyNoInteractions(states, snippets, ruleService, testingService);
    }

    @Test
    void newVersionRelintsAndRetestsEverySnippetOfTheLanguage() {
        ParserVersionState state = new ParserVersionState(LANGUAGE, "1.2.5");
        Snippet mine = snippet("printscript", "ana");
        Snippet yours = snippet("PrintScript", "beto");
        Snippet other = snippet("python", "ana");
        when(states.findById(LANGUAGE)).thenReturn(Optional.of(state));
        when(snippets.findAll()).thenReturn(List.of(mine, yours, other));

        assertEquals(2, service.revalidateIfChanged(LANGUAGE, "1.3.0"));

        verify(ruleService).lintSnippet(mine, "ana");
        verify(testingService).runAllTestsForSnippet(mine.getId(), "ana");
        verify(ruleService).lintSnippet(yours, "beto");
        verify(testingService).runAllTestsForSnippet(yours.getId(), "beto");
        verify(ruleService, never()).lintSnippet(other, "ana");
        assertEquals("1.3.0", state.getVersion());
        verify(states).save(state);
    }

    @Test
    void ownerOfOldSnippetsComesFromTheirLastRequestAndUnknownOwnersAreSkipped() {
        Snippet old = snippet("printscript", null);
        Snippet orphan = snippet("printscript", null);
        when(states.findById(LANGUAGE))
                .thenReturn(Optional.of(new ParserVersionState(LANGUAGE, "1.2.5")));
        when(snippets.findAll()).thenReturn(List.of(old, orphan));
        when(outbox.findFirstBySnippetIdOrderByCreatedAtDesc(old.getId()))
                .thenReturn(
                        Optional.of(
                                new OutboxEvent(
                                        UUID.randomUUID(),
                                        OutboxType.LINT,
                                        old.getId(),
                                        "ana",
                                        "{}",
                                        Instant.now())));
        when(outbox.findFirstBySnippetIdOrderByCreatedAtDesc(orphan.getId()))
                .thenReturn(Optional.empty());

        assertEquals(1, service.revalidateIfChanged(LANGUAGE, "1.3.0"));

        verify(ruleService).lintSnippet(old, "ana");
        verify(ruleService, never())
                .lintSnippet(org.mockito.ArgumentMatchers.eq(orphan), anyString());
        verify(testingService, never())
                .runAllTestsForSnippet(
                        org.mockito.ArgumentMatchers.eq(orphan.getId()), anyString());
    }
}
