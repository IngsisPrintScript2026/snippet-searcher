package com.ingsis.snippetManager.intermediate.engine.dto.interactive;

import java.util.List;

/** type: OUTPUT | INPUT_REQUEST | FINISHED. */
public record InteractiveEventDTO(long seq, String type, String text, List<String> errors) {
}
