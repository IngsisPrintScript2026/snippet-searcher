package com.ingsis.snippetManager.dto.engine.interactive;

import java.util.List;

public record InteractiveEventDTO(long seq, String type, String text, List<String> errors) {}
