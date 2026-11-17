package com.ingsis.snippetManager.snippet.dto.testing;

import com.ingsis.snippetManager.redis.dto.status.SnippetStatus;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** {@code status}: result of the last automatic run of the test (US #16); null if it never ran. */
public record GetTestDTO(
        UUID testId,
        UUID snippetId,
        String name,
        List<String> inputs,
        List<String> outputs,
        Map<String, String> envs,
        SnippetStatus status) {}
