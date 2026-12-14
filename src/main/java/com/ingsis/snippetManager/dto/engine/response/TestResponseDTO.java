package com.ingsis.snippetManager.dto.engine.response;

import com.ingsis.snippetManager.model.snippet.SnippetStatus;
import java.util.List;

public record TestResponseDTO(List<String> outputs, List<String> errors, SnippetStatus status) {}
