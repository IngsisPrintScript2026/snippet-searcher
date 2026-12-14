package com.ingsis.snippetManager.dto.test;

import java.util.List;

public record TestRunStartDTO(String sessionId, List<String> expectedOutputs) {}
