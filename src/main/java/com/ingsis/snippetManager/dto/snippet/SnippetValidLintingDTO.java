package com.ingsis.snippetManager.dto.snippet;

import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.model.snippet.SnippetStatus;

public record SnippetValidLintingDTO(Snippet snippet, SnippetStatus valid) {}
