package com.stocknews.mutualfund;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** A fund manager. The provider gives no id, so a manager is found by name. */
@Entity
@Table(name = "mf_fund_managers")
@Getter
@Setter
public class MfFundManager {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "manager_id")
    private Integer id;

    @Column(name = "name", nullable = false, unique = true, length = 150)
    private String name;

    @Column(name = "education", length = 1000)
    private String education;

    @Column(name = "experience", columnDefinition = "text")
    private String experience;
}
