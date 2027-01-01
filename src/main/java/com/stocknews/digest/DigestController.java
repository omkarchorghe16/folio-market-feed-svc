package com.stocknews.digest;

import com.stocknews.common.logging.ExceptionLog;
import com.stocknews.job.JobSwitchService;
import com.stocknews.job.ScheduledJob;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * REST controller for on-demand digest triggers.
 * Provides endpoints to manually trigger the daily digest without waiting for scheduled execution.
 */
@RestController
@RequestMapping("/api/digest")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "Digest", description = "Trigger scheduled news digests")
public class DigestController {
    private final DigestService digestService;
    private final JobSwitchService jobs;

    /**
     * POST /api/digest/run - Trigger the full daily digest immediately.
     */
    @PostMapping("/run")
    @Operation(summary = "Run the daily digest",
            description = "Admin only. Collects the US and India news, drops what was sent in the last days, and "
                    + "sends the digests to Slack, Telegram and WhatsApp, as the scheduled job does. The run is "
                    + "saved as the job's last run by hand. 500 when it fails.")
    public ResponseEntity<String> sendDailyDigest() {
        log.info("On-demand daily digest triggered via REST endpoint");
        try {
            jobs.runByHand(ScheduledJob.DIGEST, () -> {
                digestService.sendDailyDigest();
                return null;
            });
            return ResponseEntity.ok("Daily digest executed successfully");
        } catch (Exception e) {
            log.error("Error executing daily digest:\n{}", ExceptionLog.stackTrace(e));
            return ResponseEntity.status(500).body("Error executing digest: " + e.getMessage());
        }
    }

    /**
     * GET /api/digest/health - Health check endpoint.
     */
    @GetMapping("/health")
    @SecurityRequirements
    @Operation(summary = "Check the digest service",
            description = "Answers 200 with a short text when this service is up. It calls no provider and needs no "
                    + "sign in; the deploy scripts use it.")
    public ResponseEntity<String> health() {
        return ResponseEntity.ok("Stock News Scheduler Service is running");
    }
}
