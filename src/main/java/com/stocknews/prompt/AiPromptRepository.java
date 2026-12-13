package com.stocknews.prompt;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AiPromptRepository extends JpaRepository<AiPrompt, Integer> {
    Optional<AiPrompt> findByPromptKey(String promptKey);
}
