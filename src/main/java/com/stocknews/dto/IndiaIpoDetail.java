package com.stocknews.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** One India IPO with the details Upstox gives for it. Missing values are left out. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record IndiaIpoDetail(
        IpoListing listing,
        Integer lotSize,
        Integer minimumQuantity,
        BigDecimal faceValue,
        BigDecimal cutOffPrice,
        BigDecimal listingPrice,
        String listingExchange,
        String dailyStartTime,
        String dailyEndTime,
        String rhpUrl,
        String drhpUrl,
        Timeline timeline,
        Registrar registrar,
        List<Investor> investors,
        @io.swagger.v3.oas.annotations.media.Schema(description = "Latest NSE price of a listed IPO; absent otherwise")
        BigDecimal currentPrice
) {
    public record Timeline(LocalDate preApplyStartDate, LocalDate applicationStartDate, LocalDate applicationEndDate,
                           LocalDate allotmentStartDate, LocalDate allotmentDate, LocalDate refundInitiationDate,
                           LocalDate listingDate) {
    }

    public record Registrar(String name, String email, String contactName, String contactNumber, String website) {
    }

    /** One investor category (for example IND, HNI) with the text Upstox gives for it, if any. */
    public record Investor(String category, String description) {
    }
}
