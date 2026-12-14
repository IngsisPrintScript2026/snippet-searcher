package com.ingsis.snippetManager.repository.snippet;

import com.ingsis.snippetManager.model.snippet.Snippet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface SnippetRepository extends JpaRepository<Snippet, UUID> {

    @Query(
            """
            SELECT DISTINCT s
            FROM Snippet s
            WHERE (:name IS NULL OR LOWER(s.name) LIKE LOWER(CONCAT('%', :name, '%')))
              AND (:language IS NULL OR LOWER(s.language) = LOWER(:language))
              AND (:ids IS NULL OR s.id IN :ids)
            """)
    List<Snippet> findFilteredSnippets(
            @Param("name") String name,
            @Param("language") String language,
            @Param("ids") List<UUID> ids,
            Sort sort);

    List<Snippet> findByName(String name);

    @Query(
            """
            select s from Snippet s
            left join fetch s.testStatus
            where s.id = :snippetId
            """)
    Optional<Snippet> findByIdWithTestStatus(UUID snippetId);
}
