package com.ingsis.snippetManager.controller.snippet;

import com.ingsis.snippetManager.dto.snippet.PaginatedSnippets;
import com.ingsis.snippetManager.dto.snippet.SnippetDetailDTO;
import com.ingsis.snippetManager.dto.snippet.SnippetFilterDTO;
import com.ingsis.snippetManager.service.snippet.SnippetDownloadService;
import com.ingsis.snippetManager.service.snippet.SnippetQueryService;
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
public class SnippetQueryController {

    private final SnippetQueryService queryService;
    private final SnippetDownloadService downloadService;

    public SnippetQueryController(
            SnippetQueryService queryService, SnippetDownloadService downloadService) {
        this.queryService = queryService;
        this.downloadService = downloadService;
    }

    @PostMapping("/filter")
    public ResponseEntity<PaginatedSnippets> getSnippets(
            @AuthenticationPrincipal Jwt jwt,
            @RequestBody(required = false) SnippetFilterDTO filterDTO,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(name = "page_size", defaultValue = "10") int pageSize) {
        try {
            return ResponseEntity.ok(
                    queryService.getFilteredSnippets(filterDTO, page, pageSize, jwt));
        } catch (Exception e) {
            throw new NoSuchElementException(e.getMessage());
        }
    }

    @GetMapping("/{id}")
    public ResponseEntity<SnippetDetailDTO> getSnippetById(
            @AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
        try {
            return ResponseEntity.ok(queryService.getSnippetById(UUID.fromString(id), jwt));
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().build();
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @GetMapping("/{snippetId}/download")
    public ResponseEntity<byte[]> downloadSnippet(
            @PathVariable UUID snippetId,
            @RequestParam(defaultValue = "original") String version,
            @AuthenticationPrincipal Jwt jwt) {
        try {
            byte[] content = downloadService.download(jwt, version, snippetId);

            return ResponseEntity.ok()
                    .header(
                            "Content-Disposition",
                            "attachment; filename=\"snippet-" + snippetId + ".txt\"")
                    .header("Content-Type", "text/plain")
                    .body(content);

        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        } catch (Exception e) {
            return ResponseEntity.badRequest().build();
        }
    }
}
