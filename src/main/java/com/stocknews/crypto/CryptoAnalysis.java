package com.stocknews.crypto;

import com.stocknews.ai.SavedAnalysis;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

/**
 * The latest analysis of one coin or one group of coins by one AI provider. subjectKey is "coin:" and the upper-case
 * symbol, or "group:" and the group's name in lower case with single spaces.
 */
@Entity
@Table(name = "crypto_analyses",
        uniqueConstraints = @UniqueConstraint(columnNames = {"subject_key", "provider"}))
@Getter
@Setter
public class CryptoAnalysis extends SavedAnalysis {

    @Column(name = "subject_key", nullable = false, length = 140)
    private String subjectKey;

    /** The name as the user wrote it, for reading the table. */
    @Column(name = "subject_name", nullable = false, length = 120)
    private String subjectName;
}
