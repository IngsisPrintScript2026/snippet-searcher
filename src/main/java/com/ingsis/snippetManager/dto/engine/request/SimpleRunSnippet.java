package com.ingsis.snippetManager.dto.engine.request;

import com.ingsis.snippetManager.model.snippet.SupportedLanguage;
import java.util.UUID;

public record SimpleRunSnippet(UUID snippetId, SupportedLanguage language, String version) {}
