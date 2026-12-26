package com.stocknews.ai;

import java.lang.reflect.RecordComponent;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * Which entries of an AI answer are kept: every one that holds anything to show. An entry is left out only when it is
 * null or completely empty, so nothing the AI wrote is hidden because another of its values is missing.
 */
public final class AnalysisEntries {
    private AnalysisEntries() {
    }

    public static <T extends Record> List<T> keep(List<T> entries) {
        return entries == null ? List.of() : entries.stream().filter(AnalysisEntries::hasContent).toList();
    }

    public static boolean hasContent(Record entry) {
        if (entry == null) {
            return false;
        }
        for (RecordComponent component : entry.getClass().getRecordComponents()) {
            Object value;
            try {
                component.getAccessor().setAccessible(true);
                value = component.getAccessor().invoke(entry);
            } catch (ReflectiveOperationException exception) {
                throw new IllegalStateException("Cannot read " + component.getName(), exception);
            }
            boolean empty = value == null || (value instanceof String text && text.isBlank())
                    || (value instanceof Collection<?> items && items.stream().allMatch(Objects::isNull))
                    // A primitive flag such as forecast is not content on its own.
                    || component.getType() == boolean.class;
            if (!empty) {
                return true;
            }
        }
        return false;
    }
}
