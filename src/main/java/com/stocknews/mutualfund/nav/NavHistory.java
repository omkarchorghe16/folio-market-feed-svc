package com.stocknews.mutualfund.nav;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** The NAVs of one plan, one per working day, oldest first. */
public record NavHistory(List<NavPoint> points) {

    public record NavPoint(LocalDate date, BigDecimal nav) {
    }

    /** The NAV of the day, or of the next working day when the day has none. */
    public Optional<NavPoint> onOrAfter(LocalDate day) {
        int place = Collections.binarySearch(points, new NavPoint(day, null), Comparator.comparing(NavPoint::date));
        int index = place >= 0 ? place : -place - 1;
        return index < points.size() ? Optional.of(points.get(index)) : Optional.empty();
    }

    public LocalDate lastDate() {
        return points.getLast().date();
    }
}
