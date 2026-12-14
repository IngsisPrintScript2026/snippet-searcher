package com.ingsis.snippetManager.service.snippet;

import com.ingsis.snippetManager.dto.snippet.SnippetFilterDTO;
import com.ingsis.snippetManager.dto.snippet.filter.Order;
import com.ingsis.snippetManager.dto.snippet.filter.SortBy;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.model.snippet.SnippetStatus;
import java.util.Comparator;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

final class SnippetFilters {

    private SnippetFilters() {}

    static Stream<Snippet> apply(Stream<Snippet> stream, SnippetFilterDTO filter) {
        SnippetStatus compliance = parseCompliance(filter.compliance());
        if (filter.name() != null && !filter.name().isBlank()) {
            String nameFilter = filter.name().toLowerCase();
            stream =
                    stream.filter(
                            s ->
                                    s.getName() != null
                                            && s.getName().toLowerCase().contains(nameFilter));
        }
        if (filter.language() != null && !filter.language().isBlank()) {
            stream = stream.filter(s -> filter.language().equalsIgnoreCase(s.getLanguage()));
        }
        return compliance == null ? stream : stream.filter(s -> lintStatusOf(s) == compliance);
    }

    static SnippetStatus lintStatusOf(Snippet snippet) {
        return snippet.getLintStatus() == null ? SnippetStatus.PENDING : snippet.getLintStatus();
    }

    static SnippetStatus parseCompliance(String compliance) {
        if (compliance == null || compliance.isBlank()) {
            return null;
        }
        return switch (compliance.trim().toUpperCase()) {
            case "PASSED", "VALID", "COMPILE" -> SnippetStatus.PASSED;
            case "FAILED", "INVALID", "NOT COMPILE", "NOT_COMPILE" -> SnippetStatus.FAILED;
            case "PENDING" -> SnippetStatus.PENDING;
            case "TO_DO" -> SnippetStatus.TO_DO;
            default ->
                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST, "Invalid compliance filter: " + compliance);
        };
    }

    static Comparator<Snippet> comparatorFor(SortBy sortBy, Order order) {
        Comparator<String> text = Comparator.nullsLast(String::compareToIgnoreCase);
        Comparator<Snippet> comparator =
                switch (sortBy == null ? SortBy.NAME : sortBy) {
                    case NAME -> Comparator.comparing(Snippet::getName, text);
                    case LANGUAGE -> Comparator.comparing(Snippet::getLanguage, text);
                    case COMPLIANCE -> Comparator.comparing(SnippetFilters::lintStatusOf);
                };
        if (order == Order.DESC) {
            comparator = comparator.reversed();
        }
        return comparator.thenComparing(Snippet::getName, text);
    }
}
