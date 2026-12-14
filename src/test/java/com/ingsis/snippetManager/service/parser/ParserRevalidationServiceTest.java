package com.ingsis.snippetManager.service.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.ingsis.snippetManager.model.outbox.OutboxEvent;
import com.ingsis.snippetManager.model.outbox.OutboxType;
import com.ingsis.snippetManager.model.parser.ParserVersionState;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.repository.outbox.OutboxRepository;
import com.ingsis.snippetManager.repository.parser.ParserVersionStateRepository;
import com.ingsis.snippetManager.repository.snippet.SnippetRepository;
import com.ingsis.snippetManager.service.rule.LintService;
import com.ingsis.snippetManager.service.test.TestRunService;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ParserRevalidationServiceTest {

    private static final String LANGUAGE = "printscript";

    private final ParserVersionStateRepository states = mock(ParserVersionStateRepository.class);
    private final SnippetRepository snippets = mock(SnippetRepository.class);
    private final OutboxRepository outbox = mock(OutboxRepository.class);
    private final LintService lintService = mock(LintService.class);
    private final TestRunService testRunService = mock(TestRunService.class);

    private final ParserRevalidationService service =
            new ParserRevalidationService(states, snippets, outbox, lintService, testRunService);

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
        verifyNoInteractions(lintService, testRunService);
    }

    @Test
    void sameVersionDoesNothing() {
        when(states.findById(LANGUAGE))
                .thenReturn(Optional.of(new ParserVersionState(LANGUAGE, "1.2.5")));

        assertEquals(0, service.revalidateIfChanged(LANGUAGE, "1.2.5"));

        verify(states, never()).save(any());
        verifyNoInteractions(snippets, lintService, testRunService);
    }

    @Test
    void unknownVersionDoesNothing() {
        assertEquals(0, service.revalidateIfChanged(LANGUAGE, null));
        assertEquals(0, service.revalidateIfChanged(LANGUAGE, " "));

        verifyNoInteractions(states, snippets, lintService, testRunService);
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

        verify(lintService).lintSnippet(mine, "ana");
        verify(testRunService).runAllTestsForSnippet(mine.getId(), "ana");
        verify(lintService).lintSnippet(yours, "beto");
        verify(testRunService).runAllTestsForSnippet(yours.getId(), "beto");
        verify(lintService, never()).lintSnippet(other, "ana");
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

        verify(lintService).lintSnippet(old, "ana");
        verify(lintService, never())
                .lintSnippet(org.mockito.ArgumentMatchers.eq(orphan), anyString());
        verify(testRunService, never())
                .runAllTestsForSnippet(
                        org.mockito.ArgumentMatchers.eq(orphan.getId()), anyString());
    }
}
