package com.ingsis.snippetManager.repository.test;

import com.ingsis.snippetManager.model.test.TestCasesInput;
import com.ingsis.snippetManager.model.test.TestSnippets;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface TestCasesInputRepository extends JpaRepository<TestCasesInput, UUID> {

    public void deleteAllByTestSnippet(TestSnippets testSnippet);
}
