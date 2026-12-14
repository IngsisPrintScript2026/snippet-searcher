package com.ingsis.snippetManager.service.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ingsis.snippetManager.dto.event.result.TestResultEvent;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.model.snippet.SnippetStatus;
import com.ingsis.snippetManager.repository.snippet.SnippetRepository;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TestResultHandlerServiceTest {

    private final SnippetRepository snippets = mock(SnippetRepository.class);
    private final TestResultHandlerService handler = new TestResultHandlerService(snippets);
    private final UUID snippetId = UUID.randomUUID();
    private final UUID testId = UUID.randomUUID();

    @Test
    void storesTheResultOfTheTestInTheSnippet() {
        Snippet snippet = new Snippet("hola", "d", "printscript", "1.1");
        when(snippets.findById(snippetId)).thenReturn(Optional.of(snippet));

        handler.handle(new TestResultEvent("ana", testId, snippetId, SnippetStatus.PASSED));

        assertEquals(1, snippet.getTestStatusList().size());
        assertEquals(testId, snippet.getTestStatusList().get(0).getTestId());
        assertEquals(SnippetStatus.PASSED, snippet.getTestStatusList().get(0).getTestStatus());
        verify(snippets).save(snippet);
    }

    @Test
    void failsWhenTheSnippetDoesNotExist() {
        when(snippets.findById(snippetId)).thenReturn(Optional.empty());

        assertThrows(
                NoSuchElementException.class,
                () ->
                        handler.handle(
                                new TestResultEvent(
                                        "ana", testId, snippetId, SnippetStatus.FAILED)));
        verify(snippets, never()).save(any());
    }
}
