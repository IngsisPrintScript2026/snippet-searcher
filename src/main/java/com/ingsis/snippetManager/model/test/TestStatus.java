package com.ingsis.snippetManager.model.test;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.model.snippet.SnippetStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import java.util.UUID;

@Entity
public class TestStatus {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SnippetStatus testStatus;

    private UUID testId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "snippet_id", nullable = false)
    @JsonIgnore
    private Snippet snippet;

    public UUID getId() {
        return id;
    }

    public SnippetStatus getTestStatus() {
        return testStatus;
    }

    public UUID getTestId() {
        return testId;
    }

    public void setTestId(UUID testId) {
        this.testId = testId;
    }

    public Snippet getSnippet() {
        return snippet;
    }

    public void setTestStatus(SnippetStatus testStatus) {
        this.testStatus = testStatus;
    }

    public void setSnippet(Snippet snippet) {
        this.snippet = snippet;
    }
}
