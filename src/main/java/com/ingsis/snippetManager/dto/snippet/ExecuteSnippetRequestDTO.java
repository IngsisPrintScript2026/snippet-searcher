package com.ingsis.snippetManager.dto.snippet;

import java.util.List;
import java.util.Map;

public record ExecuteSnippetRequestDTO(List<String> inputs, Map<String, String> envs) {}
