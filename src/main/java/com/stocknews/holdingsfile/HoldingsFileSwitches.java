package com.stocknews.holdingsfile;

import com.stocknews.ai.AiSetting;
import com.stocknews.ai.AiSettingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** The administrator's switch for each file type; every type is on until it is switched off. Kept in table ai_setting. */
@Service
@RequiredArgsConstructor
@Slf4j
public class HoldingsFileSwitches {
    private final AiSettingRepository repository;

    /** One file type and whether an import accepts it. */
    public record TypeSwitch(HoldingsFileType type, String name, boolean enabled) {
    }

    @Transactional(readOnly = true)
    public List<TypeSwitch> list() {
        return Arrays.stream(HoldingsFileType.values())
                .map(type -> new TypeSwitch(type, type.label(), isEnabled(type)))
                .toList();
    }

    @Transactional(readOnly = true)
    public boolean isEnabled(HoldingsFileType type) {
        return repository.findById(key(type)).map(setting -> "true".equals(setting.getValue())).orElse(true);
    }

    @Transactional
    public void setEnabled(HoldingsFileType type, boolean enabled) {
        repository.save(new AiSetting(key(type), Boolean.toString(enabled)));
        log.info("Holdings file type switched: type={} enabled={}", type, enabled);
    }

    private static String key(HoldingsFileType type) {
        return "holdings-file." + type.name().toLowerCase(Locale.ROOT) + ".enabled";
    }
}
