package com.stocknews.screener;

import org.springframework.transaction.annotation.Transactional;
import com.stocknews.ai.AiProvider;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ScreenerResultRepository extends JpaRepository<ScreenerResult, Integer> {

    List<ScreenerResult> findByScreenKey(String screenKey);

    Optional<ScreenerResult> findByScreenKeyAndProvider(String screenKey, AiProvider provider);

    /** Removes the other providers' analyses: a subject keeps only the newest one. */
    @Transactional
    void deleteByScreenKeyAndProviderNot(String screenKey, AiProvider provider);
}
