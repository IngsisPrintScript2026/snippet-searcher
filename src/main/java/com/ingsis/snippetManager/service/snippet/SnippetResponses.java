package com.ingsis.snippetManager.service.snippet;

import com.ingsis.snippetManager.dto.engine.response.ValidationResult;
import com.ingsis.snippetManager.dto.snippet.SnippetResponseDTO;
import com.ingsis.snippetManager.model.snippet.Snippet;

final class SnippetResponses {

    static final String FAILED = "FAILED";
    static final String PENDING = "PENDING";

    private SnippetResponses() {}

    static SnippetResponseDTO pending(Snippet snippet, String user, String content) {
        return withStatus(failed(snippet, user, content, null), PENDING);
    }

    static SnippetResponseDTO withStatus(SnippetResponseDTO base, String status) {
        return new SnippetResponseDTO(
                base.id(),
                base.name(),
                base.language(),
                base.version(),
                base.user(),
                base.content(),
                status,
                base.error());
    }

    static SnippetResponseDTO failed(Snippet snippet, String user, String content, String error) {
        return new SnippetResponseDTO(
                snippet.getId(),
                snippet.getName(),
                snippet.getLanguage(),
                snippet.getVersion(),
                user,
                content,
                FAILED,
                error);
    }

    static String validationError(ValidationResult result) {
        return result.message() != null && !result.message().isBlank()
                ? result.message()
                : "Invalid snippet";
    }
}
