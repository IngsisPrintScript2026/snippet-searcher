package com.ingsis.snippetManager.dto.snippet;

import java.util.List;

public record PaginatedSnippets(
        int page, int page_size, int count, List<SnippetListItemDTO> snippets) {}
