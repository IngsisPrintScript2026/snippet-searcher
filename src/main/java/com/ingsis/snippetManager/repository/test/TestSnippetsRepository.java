package com.ingsis.snippetManager.repository.test;

import com.ingsis.snippetManager.model.test.TestSnippets;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface TestSnippetsRepository extends JpaRepository<TestSnippets, UUID> {
    List<TestSnippets> findAllBySnippetId(UUID snippetId);
}
