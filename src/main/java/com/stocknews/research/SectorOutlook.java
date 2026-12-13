package com.stocknews.research;

import java.util.List;

/** Where a sector stands and what lies ahead. Levels are LOW, MEDIUM or HIGH. */
public record SectorOutlook(
        LifeCycle lifeCycle,
        List<DemandDriver> demandDrivers,
        List<Regulation> regulation,
        List<String> regulators,
        List<Opportunity> opportunities,
        List<Risk> riskMap,
        CyclePosition cyclePosition,
        Verdict verdict) {

    /** stage is EMERGING, GROWING, MATURE or DECLINING; nature is CYCLICAL, SECULAR or DEFENSIVE. */
    public record LifeCycle(String stage, String nature, String reason) {
    }

    /** direction is TAILWIND or HEADWIND. */
    public record DemandDriver(String driver, String direction, String impact, String detail) {
    }

    /** effect is TAILWIND, HEADWIND or MIXED. */
    public record Regulation(String topic, String effect, String detail) {
    }

    /** bucket is EARNING_NOW, IN_DEVELOPMENT or SPECULATIVE. */
    public record Opportunity(String title, String bucket, String detail) {
    }

    public record Risk(String risk, String level, String detail) {
    }

    /** position is EARLY, MID, LATE or UNCLEAR. */
    public record CyclePosition(String position, String reason) {
    }

    /** An assessment of the sector, not of an investment. */
    public record Verdict(String attractiveness, String competitiveIntensity, String longTermOpportunity,
            String biggestDriver, String biggestRisk, String reasoning) {
    }
}
