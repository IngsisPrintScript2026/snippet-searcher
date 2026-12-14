package com.ingsis.snippetManager.dto.engine.request;

import com.ingsis.snippetManager.dto.engine.response.FormatterSupportedRules;
import com.ingsis.snippetManager.model.snippet.SupportedLanguage;
import java.util.UUID;

public record FormatRequestDTO(
        UUID snippetId,
        UUID formatId,
        String version,
        SupportedLanguage language,
        FormatterSupportedRules formatterSupportedRules) {}
