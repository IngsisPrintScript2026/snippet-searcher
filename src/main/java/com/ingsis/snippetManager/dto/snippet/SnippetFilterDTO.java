package com.ingsis.snippetManager.dto.snippet;

import com.ingsis.snippetManager.dto.snippet.filter.Order;
import com.ingsis.snippetManager.dto.snippet.filter.Property;
import com.ingsis.snippetManager.dto.snippet.filter.SortBy;

public record SnippetFilterDTO(
        String name,
        String language,
        String compliance,
        SortBy sortBy,
        Order order,
        Property property) {}
