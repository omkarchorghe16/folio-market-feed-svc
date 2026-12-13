package com.stocknews.mutualfund;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/**
 * The provider's answer for one plan, kept so fields can be mapped again later without fetching. The expense history
 * (about 220 KB a fund, unused) is left out.
 */
@Entity
@Table(name = "mf_fund_raw")
@Getter
@Setter
public class MfFundRaw {
    @Id
    @Column(name = "scheme_code", length = 20)
    private String schemeCode;

    @Column(name = "source", nullable = false, length = 30)
    private String source;

    @Column(name = "raw_json", nullable = false, columnDefinition = "text")
    private String rawJson;

    @Column(name = "fetched_at", nullable = false)
    private Instant fetchedAt;
}
