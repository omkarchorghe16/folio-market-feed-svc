package com.stocknews.repository;

import com.stocknews.model.MfSyncRun;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MfSyncRunRepository extends JpaRepository<MfSyncRun, Integer> {

    Optional<MfSyncRun> findFirstByOrderByStartedAtDesc();

    Optional<MfSyncRun> findFirstByStatusOrderByStartedAtDesc(MfSyncRun.Status status);

    List<MfSyncRun> findByStatus(MfSyncRun.Status status);
}
