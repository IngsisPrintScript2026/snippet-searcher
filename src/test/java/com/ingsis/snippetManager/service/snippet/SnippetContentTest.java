package com.ingsis.snippetManager.service.snippet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ingsis.snippetManager.client.AssetClient;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.model.snippet.SnippetFormatted;
import com.ingsis.snippetManager.model.snippet.SnippetStatus;
import com.ingsis.snippetManager.repository.snippet.SnippetFormattedRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

class SnippetContentTest {

    private static final String ORIGINAL = "let a:number=1;";
    private static final String FORMATTED = "let a : number = 1;";

    private final AssetClient assets = mock(AssetClient.class);
    private final SnippetFormattedRepository formatted = mock(SnippetFormattedRepository.class);
    private final SnippetContent content = new SnippetContent(assets, formatted);
    private final Snippet snippet = new Snippet(UUID.randomUUID(), "s", "", "printscript", "1.0");
    private final UUID formatId = UUID.randomUUID();

    @BeforeEach
    void bothVersionsAreStored() {
        when(assets.getSnippet(snippet.getId())).thenReturn(ResponseEntity.ok(ORIGINAL));
        when(assets.getSnippet(formatId)).thenReturn(ResponseEntity.ok(FORMATTED));
        when(formatted.findByOriginalSnippetId(snippet.getId()))
                .thenReturn(Optional.of(new SnippetFormatted(snippet.getId(), formatId)));
    }

    @Test
    void showsTheFormattedVersionOnceTheFormatFinished() {
        snippet.setFormatStatus(SnippetStatus.PASSED);
        assertEquals(FORMATTED, content.current(snippet));
        assertEquals(ORIGINAL, content.original(snippet.getId()));
    }

    @Test
    void showsTheOriginalWhileTheFormatIsPendingOrFailed() {
        snippet.setFormatStatus(SnippetStatus.PENDING);
        assertEquals(ORIGINAL, content.current(snippet));
        snippet.setFormatStatus(SnippetStatus.FAILED);
        assertEquals(ORIGINAL, content.current(snippet));
    }

    @Test
    void fallsBackToTheOriginalWhenTheFormattedVersionIsMissing() {
        snippet.setFormatStatus(SnippetStatus.PASSED);
        when(assets.getSnippet(formatId)).thenReturn(ResponseEntity.ok(""));
        assertEquals(ORIGINAL, content.current(snippet));

        when(assets.getSnippet(formatId)).thenThrow(new IllegalStateException("asset down"));
        assertEquals(ORIGINAL, content.current(snippet));

        when(formatted.findByOriginalSnippetId(snippet.getId())).thenReturn(Optional.empty());
        assertEquals(ORIGINAL, content.current(snippet));
    }
}
