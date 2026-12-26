package com.stocknews.job;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** The administrator's switches of the scheduled jobs (AdminOnlyFilter lets only an admin through). */
@RestController
@RequestMapping("/api/jobs")
@RequiredArgsConstructor
@Tag(name = "Scheduled jobs", description = "Switch each scheduled job on or off. Admin only; every job is off until switched on.")
public class JobController {
    private final JobSwitchService service;

    public record JobUpdate(@NotNull Boolean enabled) {
    }

    @GetMapping
    @Operation(summary = "Every scheduled job, its switch and its last scheduled run", description = "Admin only.")
    public List<JobStatus> list() {
        return service.list();
    }

    @PutMapping("/{job}")
    @Operation(summary = "Switch one scheduled job on or off",
            description = "Admin only. It applies from the job's next time on. Running a job by hand works either way.")
    public List<JobStatus> update(@PathVariable ScheduledJob job, @Valid @RequestBody JobUpdate update) {
        service.setEnabled(job, update.enabled());
        return service.list();
    }
}
