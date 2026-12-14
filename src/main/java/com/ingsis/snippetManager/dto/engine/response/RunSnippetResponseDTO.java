package com.ingsis.snippetManager.dto.engine.response;

import java.util.List;

public record RunSnippetResponseDTO(List<String> outputs, List<String> errors) {}
