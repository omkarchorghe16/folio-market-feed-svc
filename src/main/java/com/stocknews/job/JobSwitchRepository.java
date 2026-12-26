package com.stocknews.job;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface JobSwitchRepository extends JpaRepository<JobSwitch, String> {
}
