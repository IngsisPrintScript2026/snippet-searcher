package com.ingsis.snippetManager.controller.snippet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ingsis.snippetManager.dto.snippet.PaginatedSnippets;
import com.ingsis.snippetManager.service.snippet.SnippetDownloadService;
import com.ingsis.snippetManager.service.snippet.SnippetListService;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;

class SnippetListControllerTest {

    private final SnippetListService listService = mock(SnippetListService.class);
    private final SnippetDownloadService downloads = mock(SnippetDownloadService.class);
    private final SnippetListController controller =
            new SnippetListController(listService, downloads);
    private final Jwt jwt = Jwt.withTokenValue("t").header("alg", "none").subject("ana").build();
    private final UUID id = UUID.randomUUID();

    @Test
    void listsAndReads() {
        PaginatedSnippets page = new PaginatedSnippets(0, 10, 0, List.of());
        when(listService.getFilteredSnippets(any(), anyInt(), anyInt(), eq(jwt))).thenReturn(page);
        assertEquals(page, controller.getSnippets(jwt, null, 0, 10).getBody());
        when(listService.getFilteredSnippets(any(), anyInt(), anyInt(), eq(jwt)))
                .thenThrow(new IllegalStateException("x"));
        assertThrows(NoSuchElementException.class, () -> controller.getSnippets(jwt, null, 0, 10));

        when(listService.getSnippetById(id, jwt)).thenThrow(new NoSuchElementException());
        assertEquals(
                HttpStatus.FORBIDDEN,
                controller.getSnippetById(jwt, id.toString()).getStatusCode());
        assertEquals(
                HttpStatus.BAD_REQUEST,
                controller.getSnippetById(jwt, "no-es-un-uuid").getStatusCode());
    }

    @Test
    void downloadsTheSnippet() throws Exception {
        when(downloads.download(jwt, "original", id))
                .thenReturn("println(1);".getBytes())
                .thenThrow(new NoSuchElementException())
                .thenThrow(new IllegalStateException());
        assertEquals(
                "println(1);",
                new String(controller.downloadSnippet(id, "original", jwt).getBody()));
        assertEquals(
                HttpStatus.FORBIDDEN,
                controller.downloadSnippet(id, "original", jwt).getStatusCode());
        assertEquals(
                HttpStatus.BAD_REQUEST,
                controller.downloadSnippet(id, "original", jwt).getStatusCode());
    }
}
