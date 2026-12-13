package com.stocknews.mutualfund;

import com.stocknews.ai.SavedAnalysis;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

/**
 * The latest AI analysis of a mutual fund category or a fund by one provider. subjectKey is "category:" and the
 * category key, or "fund:" and the Direct plan's scheme code.
 */
@Entity
@Table(name = "mf_analyses", uniqueConstraints = @UniqueConstraint(columnNames = {"subject_key", "provider"}))
@Getter
@Setter
public class MfAnalysis extends SavedAnalysis {

    @Column(name = "subject_key", nullable = false, length = 140)
    private String subjectKey;

    /** The category or fund name, for reading the table. */
    @Column(name = "subject_name", nullable = false, length = 250)
    private String subjectName;
}
