package com.stocknews.mutualfund;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;

/** A manager of a fund, and since when. A manager can run many funds and a fund can have many managers. */
@Entity
@Table(name = "mf_fund_manager_funds", uniqueConstraints = @UniqueConstraint(columnNames = {"fund_id", "manager_id"}))
@Getter
@Setter
public class MfFundManagement {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @Column(name = "fund_id", nullable = false)
    private Integer fundId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "manager_id", nullable = false)
    private MfFundManager manager;

    @Column(name = "managing_since")
    private LocalDate managingSince;
}
