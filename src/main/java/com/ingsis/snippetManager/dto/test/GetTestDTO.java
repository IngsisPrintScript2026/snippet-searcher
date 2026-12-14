package com.ingsis.snippetManager.dto.test;

import com.ingsis.snippetManager.model.snippet.SnippetStatus;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record GetTestDTO(
        UUID testId,
        UUID snippetId,
        String name,
        List<String> inputs,
        List<String> outputs,
        Map<String, String> envs,
        SnippetStatus status) {}
