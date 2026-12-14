package com.ingsis.snippetManager.controller.snippet;

import com.ingsis.snippetManager.dto.snippet.RequestFileDTO;
import com.ingsis.snippetManager.dto.snippet.RequestSnippetDTO;
import com.ingsis.snippetManager.dto.snippet.ShareDTO;
import com.ingsis.snippetManager.dto.snippet.SnippetResponseDTO;
import com.ingsis.snippetManager.exception.AlreadySharedException;
import com.ingsis.snippetManager.mapper.Converter;
import com.ingsis.snippetManager.model.permission.AuthorizationActions;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.service.snippet.SnippetDeletionService;
import com.ingsis.snippetManager.service.snippet.SnippetService;
import com.ingsis.snippetManager.service.snippet.SnippetShareService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/snippet")
public class SnippetController {

    private final SnippetService snippetService;
    private final SnippetDeletionService deletionService;
    private final SnippetShareService shareService;
    private final Converter converter;

    public SnippetController(
            SnippetService snippetService,
            SnippetDeletionService deletionService,
            SnippetShareService shareService,
            Converter converter) {
        this.snippetService = snippetService;
        this.deletionService = deletionService;
        this.shareService = shareService;
        this.converter = converter;
    }

    private Snippet getSnippetFromFile(RequestFileDTO fileDTO) {
        return converter.convertFileToSnippet(fileDTO);
    }

    private Snippet getSnippetFromText(RequestSnippetDTO fileDTO) {
        return converter.convertToSnippet(fileDTO);
    }

    private ResponseEntity<SnippetResponseDTO> createSnippetCommon(
            Snippet snippet, String content, Jwt jwt) {
        try {
            return toResponse(
                    snippetService.createSnippet(snippet, jwt, AuthorizationActions.ALL, content));
        } catch (NoSuchElementException a) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        } catch (Exception e) {
            return ResponseEntity.badRequest().build();
        }
    }

    private ResponseEntity<SnippetResponseDTO> updateSnippetCommon(
            UUID id, Snippet snippet, String content, Jwt jwt) {
        try {
            return toResponse(snippetService.updateSnippet(id, jwt, snippet, content));
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        } catch (Exception a) {
            return ResponseEntity.badRequest().build();
        }
    }

    private static ResponseEntity<SnippetResponseDTO> toResponse(SnippetResponseDTO dto) {
        if ("FAILED".equals(dto.status())) {
            return ResponseEntity.unprocessableEntity().body(dto);
        }
        return ResponseEntity.ok(dto);
    }

    @PostMapping("/create/file")
    public ResponseEntity<SnippetResponseDTO> createSnippetFromFile(
            @ModelAttribute RequestFileDTO fileDTO, @AuthenticationPrincipal Jwt jwt)
            throws IOException {
        Snippet snippet = getSnippetFromFile(fileDTO);
        String content = new String(fileDTO.file().getBytes(), StandardCharsets.UTF_8);
        return createSnippetCommon(snippet, content, jwt);
    }

    @PostMapping("/create/text")
    public ResponseEntity<SnippetResponseDTO> createSnippetFromText(
            @RequestBody RequestSnippetDTO snippetDTO, @AuthenticationPrincipal Jwt jwt) {
        Snippet snippet = getSnippetFromText(snippetDTO);
        String content = snippetDTO.content();
        return createSnippetCommon(snippet, content, jwt);
    }

    @PutMapping("/{id}/update/file")
    public ResponseEntity<SnippetResponseDTO> updateSnippetFromFile(
            @PathVariable UUID id,
            @ModelAttribute RequestFileDTO fileDTO,
            @AuthenticationPrincipal Jwt jwt)
            throws IOException {
        Snippet snippet = getSnippetFromFile(fileDTO);
        String content = new String(fileDTO.file().getBytes(), StandardCharsets.UTF_8);
        return updateSnippetCommon(id, snippet, content, jwt);
    }

    @PutMapping("/{id}/update/text")
    public ResponseEntity<SnippetResponseDTO> updateSnippetFromText(
            @PathVariable UUID id,
            @RequestBody RequestSnippetDTO snippetDTO,
            @AuthenticationPrincipal Jwt jwt) {
        Snippet snippet = getSnippetFromText(snippetDTO);
        String content = snippetDTO.content();
        return updateSnippetCommon(id, snippet, content, jwt);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<String> deleteSnippet(
            @PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return deletionService.deleteSnippet(id, jwt);
    }

    @PutMapping("/{snippetId}/share")
    public ResponseEntity<?> shareSnippet(
            @AuthenticationPrincipal Jwt jwt,
            @RequestBody ShareDTO shareSnippetDTO,
            @PathVariable UUID snippetId) {
        try {
            return ResponseEntity.ok(shareService.shareSnippet(snippetId, jwt, shareSnippetDTO));
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        } catch (NoSuchElementException a) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).build();
        } catch (AlreadySharedException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(Map.of("error", e.getMessage()));
        }
    }
}
