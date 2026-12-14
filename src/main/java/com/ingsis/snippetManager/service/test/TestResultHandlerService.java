package com.ingsis.snippetManager.service.test;

import com.ingsis.snippetManager.dto.event.result.TestResultEvent;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.repository.snippet.SnippetRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TestResultHandlerService {

    private final SnippetRepository snippetRepository;

    public TestResultHandlerService(SnippetRepository snippetRepository) {
        this.snippetRepository = snippetRepository;
    }

    @Transactional
    public void handle(TestResultEvent event) {

        Snippet snippet = snippetRepository.findById(event.snippetId()).orElseThrow();

        snippet.addOrUpdateTestStatus(event.testId(), event.status());
        snippetRepository.save(snippet);
    }
}
