package com.ingsis.snippetManager.service.snippet;

import com.ingsis.snippetManager.client.AssetClient;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.model.snippet.SnippetFormatted;
import com.ingsis.snippetManager.model.snippet.SnippetStatus;
import com.ingsis.snippetManager.repository.snippet.SnippetFormattedRepository;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

@Component
public class SnippetContent {

    private static final Logger logger = LoggerFactory.getLogger(SnippetContent.class);
    private final AssetClient assetClient;
    private final SnippetFormattedRepository formattedRepository;

    public SnippetContent(AssetClient assetClient, SnippetFormattedRepository formattedRepository) {
        this.assetClient = assetClient;
        this.formattedRepository = formattedRepository;
    }

    public String current(Snippet snippet) {
        if (snippet.getFormatStatus() == SnippetStatus.PASSED) {
            Optional<String> formatted = formattedOf(snippet.getId());
            if (formatted.isPresent()) {
                return formatted.get();
            }
        }
        return original(snippet.getId());
    }

    public String original(UUID snippetId) {
        return bodyOf(assetClient.getSnippet(snippetId));
    }

    private Optional<String> formattedOf(UUID snippetId) {
        try {
            return formattedRepository
                    .findByOriginalSnippetId(snippetId)
                    .map(SnippetFormatted::getFormattedSnippetId)
                    .map(id -> bodyOf(assetClient.getSnippet(id)))
                    .filter(body -> !body.isBlank());
        } catch (RuntimeException e) {
            logger.warn("Formatted version of {} unavailable: {}", snippetId, e.getMessage());
            return Optional.empty();
        }
    }

    private static String bodyOf(ResponseEntity<String> response) {
        return response != null && response.getBody() != null ? response.getBody() : "";
    }
}
