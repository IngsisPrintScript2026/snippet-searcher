package com.ingsis.snippetManager.dto.engine.request;

import com.ingsis.snippetManager.dto.engine.response.LintSupportedRules;
import com.ingsis.snippetManager.model.snippet.SupportedLanguage;
import java.util.UUID;

public record LintRequestDTO(
        UUID snippetId, SupportedLanguage language, String version, LintSupportedRules rules) {}
