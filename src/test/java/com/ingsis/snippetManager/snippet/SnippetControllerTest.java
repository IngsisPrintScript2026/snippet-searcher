package com.ingsis.snippetManager.snippet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ingsis.snippetManager.intermediate.engine.dto.interactive.InteractiveInputRequest;
import com.ingsis.snippetManager.intermediate.engine.dto.interactive.InteractiveStartDTO;
import com.ingsis.snippetManager.intermediate.engine.dto.response.RunSnippetResponseDTO;
import com.ingsis.snippetManager.intermediate.permissions.AuthorizationActions;
import com.ingsis.snippetManager.snippet.dto.Converter;
import com.ingsis.snippetManager.snippet.dto.ExecuteSnippetRequestDTO;
import com.ingsis.snippetManager.snippet.dto.PaginatedSnippets;
import com.ingsis.snippetManager.snippet.dto.snippetDTO.RequestFileDTO;
import com.ingsis.snippetManager.snippet.dto.snippetDTO.RequestSnippetDTO;
import com.ingsis.snippetManager.snippet.dto.snippetDTO.ShareDTO;
import com.ingsis.snippetManager.snippet.dto.snippetDTO.SnippetResponseDTO;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.jwt.Jwt;

/** US #1-#7, #10 and #13: HTTP statuses of the snippet endpoints. */
class SnippetControllerTest {

    private final SnippetService service = mock(SnippetService.class);
    private final SnippetController controller = new SnippetController(service, new Converter());
    private final Jwt jwt = Jwt.withTokenValue("t").header("alg", "none").subject("ana").build();
    private final UUID id = UUID.randomUUID();
    private final RequestSnippetDTO text =
            new RequestSnippetDTO("hola", "d", "printscript", "1.0", "println(1);");
    private final RequestFileDTO file =
            new RequestFileDTO(
                    "hola",
                    "d",
                    "printscript",
                    "1.0",
                    new MockMultipartFile(
                            "file", "hola.pisp", "text/plain", "println(1);".getBytes()));

    private static SnippetResponseDTO result(String status) {
        return new SnippetResponseDTO(
                UUID.randomUUID(), "hola", "printscript", "1.0", "ana", "", status, null);
    }

    @Test
    void createAnswers200422403Or400() throws Exception {
        when(service.createSnippet(any(), eq(jwt), eq(AuthorizationActions.ALL), anyString()))
                .thenReturn(result("PENDING"))
                .thenReturn(result("FAILED"))
                .thenThrow(new NoSuchElementException())
                .thenThrow(new IllegalStateException());

        assertEquals(HttpStatus.OK, controller.createSnippetFromText(text, jwt).getStatusCode());
        assertEquals(
                HttpStatus.UNPROCESSABLE_ENTITY,
                controller.createSnippetFromFile(file, jwt).getStatusCode());
        assertEquals(
                HttpStatus.FORBIDDEN, controller.createSnippetFromText(text, jwt).getStatusCode());
        assertEquals(
                HttpStatus.BAD_REQUEST,
                controller.createSnippetFromText(text, jwt).getStatusCode());
    }

    @Test
    void updateAnswersTheSameWay() throws Exception {
        when(service.updateSnippet(eq(id), eq(jwt), any(), anyString()))
                .thenReturn(result("PENDING"))
                .thenThrow(new NoSuchElementException())
                .thenThrow(new IllegalStateException());

        assertEquals(
                HttpStatus.OK, controller.updateSnippetFromFile(id, file, jwt).getStatusCode());
        assertEquals(
                HttpStatus.FORBIDDEN,
                controller.updateSnippetFromText(id, text, jwt).getStatusCode());
        assertEquals(
                HttpStatus.BAD_REQUEST,
                controller.updateSnippetFromText(id, text, jwt).getStatusCode());
    }

    @Test
    void listsAndReads() {
        PaginatedSnippets page = new PaginatedSnippets(0, 10, 0, List.of());
        when(service.getFilteredSnippets(any(), anyInt(), anyInt(), eq(jwt))).thenReturn(page);
        assertEquals(page, controller.getSnippets(jwt, null, 0, 10).getBody());
        when(service.getFilteredSnippets(any(), anyInt(), anyInt(), eq(jwt)))
                .thenThrow(new IllegalStateException("x"));
        assertThrows(NoSuchElementException.class, () -> controller.getSnippets(jwt, null, 0, 10));

        when(service.getSnippetById(id, jwt)).thenThrow(new NoSuchElementException());
        assertEquals(
                HttpStatus.FORBIDDEN,
                controller.getSnippetById(jwt, id.toString()).getStatusCode());
        assertEquals(
                HttpStatus.BAD_REQUEST,
                controller.getSnippetById(jwt, "no-es-un-uuid").getStatusCode());
    }

    @Test
    void sharesDeletesAndDownloads() throws Exception {
        ShareDTO share = new ShareDTO("pepe", AuthorizationActions.READ);
        when(service.shareSnippet(id, jwt, share))
                .thenReturn(result("PASSED"))
                .thenThrow(new SecurityException())
                .thenThrow(new NoSuchElementException())
                .thenThrow(new AlreadySharedException())
                .thenThrow(new IllegalStateException("permissions down"));
        assertEquals(HttpStatus.OK, controller.shareSnippet(jwt, share, id).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controller.shareSnippet(jwt, share, id).getStatusCode());
        assertEquals(
                HttpStatus.BAD_REQUEST, controller.shareSnippet(jwt, share, id).getStatusCode());
        var conflict = controller.shareSnippet(jwt, share, id);
        assertEquals(HttpStatus.CONFLICT, conflict.getStatusCode());
        assertEquals(
                Map.of("error", "That user already has access to this snippet"),
                conflict.getBody());
        assertEquals(
                HttpStatus.BAD_GATEWAY, controller.shareSnippet(jwt, share, id).getStatusCode());

        when(service.deleteSnippet(id, jwt)).thenReturn(ResponseEntity.ok("borrado"));
        assertEquals("borrado", controller.deleteSnippet(id, jwt).getBody());

        when(service.download(jwt, "original", id))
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

    @Test
    void executesAndRunsInteractively() {
        when(service.execute(id, jwt, List.of(), Map.of()))
                .thenReturn(new RunSnippetResponseDTO(List.of("1"), List.of()))
                .thenThrow(new NoSuchElementException());
        ExecuteSnippetRequestDTO exec = new ExecuteSnippetRequestDTO(List.of(), Map.of());
        assertEquals(List.of("1"), controller.executeSnippet(jwt, id, exec).getBody().outputs());
        assertEquals(
                HttpStatus.FORBIDDEN, controller.executeSnippet(jwt, id, exec).getStatusCode());

        when(service.startInteractive(id, jwt, null)).thenThrow(new NoSuchElementException());
        assertEquals(
                HttpStatus.FORBIDDEN, controller.startInteractive(jwt, id, null).getStatusCode());
        when(service.startInteractive(id, jwt, Map.of())).thenReturn(ResponseEntity.ok().build());
        assertEquals(
                HttpStatus.OK,
                controller
                        .startInteractive(jwt, id, new InteractiveStartDTO(Map.of()))
                        .getStatusCode());

        when(service.interactiveEvents("s1", 0, jwt)).thenReturn(ResponseEntity.ok().build());
        assertEquals(HttpStatus.OK, controller.interactiveEvents(jwt, "s1", 0).getStatusCode());
        when(service.interactiveInput(eq("s1"), any(InteractiveInputRequest.class), eq(jwt)))
                .thenReturn(ResponseEntity.accepted().build());
        assertEquals(
                HttpStatus.ACCEPTED, controller.interactiveInput(jwt, "s1", null).getStatusCode());
    }
}
