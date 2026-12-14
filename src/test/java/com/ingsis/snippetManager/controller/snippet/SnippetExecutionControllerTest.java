package com.ingsis.snippetManager.controller.snippet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ingsis.snippetManager.dto.engine.interactive.InteractiveInputRequest;
import com.ingsis.snippetManager.dto.engine.interactive.InteractiveStartDTO;
import com.ingsis.snippetManager.dto.engine.response.RunSnippetResponseDTO;
import com.ingsis.snippetManager.dto.snippet.ExecuteSnippetRequestDTO;
import com.ingsis.snippetManager.service.snippet.SnippetExecutionService;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

class SnippetExecutionControllerTest {

    private final SnippetExecutionService execution = mock(SnippetExecutionService.class);
    private final SnippetExecutionController controller = new SnippetExecutionController(execution);
    private final Jwt jwt = Jwt.withTokenValue("t").header("alg", "none").subject("ana").build();
    private final UUID id = UUID.randomUUID();

    @Test
    void executesAndRunsInteractively() {
        when(execution.execute(id, jwt, List.of(), Map.of()))
                .thenReturn(new RunSnippetResponseDTO(List.of("1"), List.of()))
                .thenThrow(new NoSuchElementException());
        ExecuteSnippetRequestDTO exec = new ExecuteSnippetRequestDTO(List.of(), Map.of());
        assertEquals(List.of("1"), controller.executeSnippet(jwt, id, exec).getBody().outputs());
        assertEquals(
                HttpStatus.FORBIDDEN, controller.executeSnippet(jwt, id, exec).getStatusCode());

        when(execution.startInteractive(id, jwt, null)).thenThrow(new NoSuchElementException());
        assertEquals(
                HttpStatus.FORBIDDEN, controller.startInteractive(jwt, id, null).getStatusCode());
        when(execution.startInteractive(id, jwt, Map.of())).thenReturn(ResponseEntity.ok().build());
        assertEquals(
                HttpStatus.OK,
                controller
                        .startInteractive(jwt, id, new InteractiveStartDTO(Map.of()))
                        .getStatusCode());

        when(execution.interactiveEvents("s1", 0, jwt)).thenReturn(ResponseEntity.ok().build());
        assertEquals(HttpStatus.OK, controller.interactiveEvents(jwt, "s1", 0).getStatusCode());
        when(execution.interactiveInput(eq("s1"), any(InteractiveInputRequest.class), eq(jwt)))
                .thenReturn(ResponseEntity.accepted().build());
        assertEquals(
                HttpStatus.ACCEPTED, controller.interactiveInput(jwt, "s1", null).getStatusCode());
    }
}
