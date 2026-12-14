package com.ingsis.snippetManager.controller.snippet;

import com.ingsis.snippetManager.dto.engine.interactive.InteractiveEventsResponse;
import com.ingsis.snippetManager.dto.engine.interactive.InteractiveInputRequest;
import com.ingsis.snippetManager.dto.engine.interactive.InteractiveStartDTO;
import com.ingsis.snippetManager.dto.engine.interactive.StartInteractiveResponse;
import com.ingsis.snippetManager.dto.engine.response.RunSnippetResponseDTO;
import com.ingsis.snippetManager.dto.snippet.ExecuteSnippetRequestDTO;
import com.ingsis.snippetManager.service.snippet.SnippetExecutionService;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/snippet")
public class SnippetExecutionController {

    private final SnippetExecutionService executionService;

    public SnippetExecutionController(SnippetExecutionService executionService) {
        this.executionService = executionService;
    }

    @PostMapping("/{snippetId}/execute")
    public ResponseEntity<RunSnippetResponseDTO> executeSnippet(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID snippetId,
            @RequestBody ExecuteSnippetRequestDTO exec) {
        try {
            return ResponseEntity.ok(
                    executionService.execute(snippetId, jwt, exec.inputs(), exec.envs()));
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
    }

    @PostMapping("/{snippetId}/interactive")
    public ResponseEntity<StartInteractiveResponse> startInteractive(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID snippetId,
            @RequestBody(required = false) InteractiveStartDTO body) {
        try {
            return executionService.startInteractive(
                    snippetId, jwt, body == null ? null : body.envs());
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
    }

    @GetMapping("/interactive/{sessionId}/events")
    public ResponseEntity<InteractiveEventsResponse> interactiveEvents(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String sessionId,
            @RequestParam(defaultValue = "0") long from) {
        return executionService.interactiveEvents(sessionId, from, jwt);
    }

    @PostMapping("/interactive/{sessionId}/input")
    public ResponseEntity<Void> interactiveInput(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String sessionId,
            @RequestBody InteractiveInputRequest body) {
        return executionService.interactiveInput(
                sessionId, body == null ? new InteractiveInputRequest("", null) : body, jwt);
    }
}
