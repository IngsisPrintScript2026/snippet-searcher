package com.ingsis.snippetManager.intermediate.test.model.dto;

import java.util.List;

/**
 * US #9: a test run streamed like an interactive one. The UI reads the outputs from the session's
 * events (GET /snippet/interactive/{sessionId}/events) and compares them with expectedOutputs as
 * they arrive.
 */
public record TestRunStartDTO(String sessionId, List<String> expectedOutputs) {}
