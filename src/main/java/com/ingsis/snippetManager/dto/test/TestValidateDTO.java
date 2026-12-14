package com.ingsis.snippetManager.dto.test;

import com.ingsis.snippetManager.model.snippet.SnippetStatus;
import java.util.UUID;

public record TestValidateDTO(UUID testId, SnippetStatus testStatus) {}
