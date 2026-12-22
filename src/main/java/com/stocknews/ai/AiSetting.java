package com.stocknews.ai;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One setting an administrator changes at run time (the Claude switch and model), kept as name and value. */
@Entity
@Table(name = "ai_setting")
@Getter
@Setter
@NoArgsConstructor
public class AiSetting {

    @Id
    @Column(name = "name", length = 60)
    private String name;

    @Column(name = "setting_value", nullable = false, length = 200)
    private String value;

    public AiSetting(String name, String value) {
        this.name = name;
        this.value = value;
    }
}
