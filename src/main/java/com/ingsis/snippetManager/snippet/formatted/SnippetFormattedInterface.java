package com.ingsis.snippetManager.snippet.formatted;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SnippetFormattedInterface extends JpaRepository<SnippetFormatted, UUID> {
    Optional<SnippetFormatted> findFirstByOriginalSnippetId(UUID originalSnippetId);

    /**
     * The formatted copy of a snippet. Earlier versions saved a new mapping on every manual format,
     * so a snippet may have several: any of them points to the same asset slot, take the first
     * instead of failing.
     */
    default Optional<SnippetFormatted> findByOriginalSnippetId(UUID originalSnippetId) {
        return findFirstByOriginalSnippetId(originalSnippetId);
    }
}
