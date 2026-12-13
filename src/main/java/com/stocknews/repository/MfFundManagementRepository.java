package com.stocknews.repository;

import com.stocknews.model.MfFundManagement;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface MfFundManagementRepository extends JpaRepository<MfFundManagement, Integer> {

    @EntityGraph(attributePaths = "manager")
    List<MfFundManagement> findByFundIdOrderByManagingSinceAsc(Integer fundId);

    @Modifying
    @Query("delete from MfFundManagement link where link.fundId = :fundId")
    void deleteByFundId(Integer fundId);
}
