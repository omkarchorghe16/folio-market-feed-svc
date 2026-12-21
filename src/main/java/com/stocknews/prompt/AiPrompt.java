package com.stocknews.prompt;

import com.stocknews.common.model.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * A prompt edited from the UI; it replaces the built-in default of the same key. Kept in its own schema, ai_prompts,
 * which Hibernate creates.
 */
@Entity
@Table(schema = "ai_prompts", name = "prompts")
@Getter
@Setter
public class AiPrompt extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "prompt_id")
    private Integer id;

    @Column(name = "prompt_key", nullable = false, unique = true, length = 50)
    private String promptKey;

    @Column(name = "content", nullable = false, columnDefinition = "text")
    private String content;

    /** The built-in default as it was at the first save; kept for reference, nothing reads it. */
    @Column(name = "original_content", nullable = false, columnDefinition = "text")
    private String originalContent;
}
