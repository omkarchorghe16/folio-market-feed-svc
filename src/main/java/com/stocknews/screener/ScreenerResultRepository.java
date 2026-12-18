package com.stocknews.screener;

import com.stocknews.ai.AiProvider;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ScreenerResultRepository extends JpaRepository<ScreenerResult, Integer> {

    List<ScreenerResult> findByScreenKey(String screenKey);

    Optional<ScreenerResult> findByScreenKeyAndProvider(String screenKey, AiProvider provider);
}
