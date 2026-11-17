package com.ingsis.snippetManager.intermediate.engine.dto.interactive;

import java.util.List;

public record InteractiveEventsResponse(
        List<InteractiveEventDTO> events, long next, boolean finished) {}
