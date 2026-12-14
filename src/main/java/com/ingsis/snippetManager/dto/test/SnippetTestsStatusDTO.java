package com.ingsis.snippetManager.dto.test;

import java.util.List;
import java.util.UUID;

public record SnippetTestsStatusDTO(
        UUID snippetId, String snippetName, List<TestValidateDTO> tests) {}
