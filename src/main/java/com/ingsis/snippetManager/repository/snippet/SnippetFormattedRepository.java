package com.ingsis.snippetManager.repository.snippet;

import com.ingsis.snippetManager.model.snippet.SnippetFormatted;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SnippetFormattedRepository extends JpaRepository<SnippetFormatted, UUID> {
    Optional<SnippetFormatted> findFirstByOriginalSnippetId(UUID originalSnippetId);

    default Optional<SnippetFormatted> findByOriginalSnippetId(UUID originalSnippetId) {
        return findFirstByOriginalSnippetId(originalSnippetId);
    }
}
