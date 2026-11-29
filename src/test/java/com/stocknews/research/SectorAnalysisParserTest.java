package com.stocknews.research;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.ai.AiProviderException;
import com.stocknews.dto.SectorAnalysisContent;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SectorAnalysisParserTest {
    private final SectorAnalysisParser parser = new SectorAnalysisParser(new ObjectMapper());

    @Test
    void leavesOutUnusableEntriesAndSortsYears() {
        SectorAnalysisContent content = parser.parse("""
                {"summary":"Banks lend.","extra":1,
                 "segments":[{"name":"Retail","sharePercent":60},{"name":"Bad","sharePercent":140},null],
                 "marketSize":{"unit":"USD bn","points":[{"year":2027,"value":12,"forecast":true},
                   {"year":2025,"value":10,"forecast":false},{"year":2026,"value":-1}]},
                 "industries":[{"name":"Retail banking","outlook":"GREAT"}],
                 "swot":{"strengths":["Scale",""]}}
                """);

        assertEquals(1, content.segments().size());
        assertEquals(List.of(2025, 2027),
                content.marketSize().points().stream().map(point -> point.year()).toList());
        assertEquals("NEUTRAL", content.industries().get(0).outlook());
        assertEquals(List.of("Scale"), content.swot().strengths());
        assertTrue(content.risks().isEmpty());
    }

    @Test
    void rejectsAnAnswerWithoutASummary() {
        assertThrows(AiProviderException.class, () -> parser.parse("{\"summary\":\" \"}"));
        assertThrows(AiProviderException.class, () -> parser.parse("not json"));
    }
}
