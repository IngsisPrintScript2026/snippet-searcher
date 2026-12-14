package com.ingsis.snippetManager.service.snippet;

import com.ingsis.snippetManager.client.AssetClient;
import com.ingsis.snippetManager.model.snippet.SnippetFormatted;
import com.ingsis.snippetManager.repository.snippet.SnippetFormattedRepository;
import com.ingsis.snippetManager.repository.snippet.SnippetRepository;
import com.ingsis.snippetManager.service.permission.SnippetAccess;
import com.ingsis.snippetManager.service.rule.FormatService;
import java.nio.charset.StandardCharsets;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

@Service
public class SnippetDownloadService {

    private static final Logger logger = LoggerFactory.getLogger(SnippetDownloadService.class);
    private final SnippetRepository repository;
    private final SnippetFormattedRepository snippetFormattedRepository;
    private final AssetClient assetClient;
    private final SnippetAccess access;
    private final FormatService formatService;

    public SnippetDownloadService(
            SnippetRepository repository,
            SnippetFormattedRepository snippetFormattedRepository,
            AssetClient assetClient,
            SnippetAccess access,
            FormatService formatService) {
        this.repository = repository;
        this.snippetFormattedRepository = snippetFormattedRepository;
        this.assetClient = assetClient;
        this.access = access;
        this.formatService = formatService;
    }

    public String downloadSnippetContent(UUID snippetId) {
        try {
            UUID id =
                    repository
                            .findById(snippetId)
                            .orElseThrow(() -> new RuntimeException("Snippet not found"))
                            .getId();
            return bodyOf(assetClient.getSnippet(id));
        } catch (Exception e) {
            logger.error(
                    "Error downloading snippet content for {}: {}", snippetId, e.getMessage(), e);
            throw new NoSuchElementException(e);
        }
    }

    public String downloadFormattedSnippetContent(UUID snippetId) {
        try {
            SnippetFormatted mapping =
                    snippetFormattedRepository
                            .findByOriginalSnippetId(snippetId)
                            .orElseThrow(() -> new NoSuchElementException("Not formatted yet"));
            return bodyOf(assetClient.getSnippet(mapping.getFormattedSnippetId()));
        } catch (Exception e) {
            logger.error(
                    "Error downloading formatted snippet for {}: {}", snippetId, e.getMessage(), e);
            throw new NoSuchElementException(e);
        }
    }

    private static String bodyOf(ResponseEntity<String> response) {
        return response.getBody() != null ? response.getBody() : "";
    }

    public byte[] download(Jwt jwt, String version, UUID snippetId) {
        if (!access.canRead(jwt, snippetId)) {
            throw new RuntimeException("Snippet validation failed");
        }
        String content;
        if ("original".equals(version)) {
            content = downloadSnippetContent(snippetId);
        } else if ("formatted".equals(version)) {
            if (snippetFormattedRepository.findByOriginalSnippetId(snippetId).isEmpty()) {
                formatService.formatSnippet(snippetId, jwt);
            }
            content = downloadFormattedSnippetContent(snippetId);
        } else {
            throw new RuntimeException("Unsupported version");
        }
        return content.getBytes(StandardCharsets.UTF_8);
    }
}
