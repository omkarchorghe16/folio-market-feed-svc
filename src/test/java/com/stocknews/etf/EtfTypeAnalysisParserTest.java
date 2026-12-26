package com.stocknews.etf;

import com.stocknews.ai.StockRow;
import java.util.List;
import com.stocknews.ai.AiProviderException;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EtfTypeAnalysisParserTest {
    private final EtfTypeAnalysisParser parser = new EtfTypeAnalysisParser(JsonMapper.builderWithJackson2Defaults().build());

    @Test
    void leavesOutUnusableEntriesAndFixesUnknownValues() {
        EtfTypeAnalysisContent content = parser.parse("""
                {"summary":"Gold ETFs hold bullion.","extra":1,
                 "composition":[{"name":"Physical gold","sharePercent":95},{"name":"Cash","sharePercent":150},{"name":" "}],
                 "topHoldings":[{"name":"Gold bullion","symbol":"XAU","weightPercent":-5},null],
                 "drivers":[{"title":"Real rates","effect":"tailwind","impact":"huge"}],
                 "risks":[{"title":"Price swings","level":"severe"},{"title":""}],
                 "etfs":[{"name":"GoldBees","symbol":"GOLDBEES"},{"name":"","symbol":""}],
                 "verdict":{"attractiveness":"high","riskLevel":"very_high","diversification":"x","productQuality":"strong",
                            "opportunity":"?","researchFurther":["GOLDBEES",""],"avoid":null},
                 "usedFor":["Hedge",""],"sources":null}
                """);

        assertEquals(2, content.composition().size());
        assertEquals(95.0, content.composition().get(0).sharePercent());
        assertNull(content.composition().get(1).sharePercent());
        assertNull(content.topHoldings().get(0).weightPercent());
        assertEquals("TAILWIND", content.drivers().get(0).effect());
        assertEquals("MEDIUM", content.drivers().get(0).impact());
        assertEquals(1, content.risks().size());
        assertEquals("MEDIUM", content.risks().get(0).level());
        assertEquals(1, content.etfs().size());
        assertEquals("HIGH", content.verdict().attractiveness());
        assertEquals("VERY_HIGH", content.verdict().riskLevel());
        assertEquals("NOT_APPLICABLE", content.verdict().diversification());
        assertEquals("STRONG", content.verdict().productQuality());
        assertEquals("MEDIUM", content.verdict().opportunity());
        assertEquals(1, content.verdict().researchFurther().size());
        assertEquals(0, content.verdict().avoid().size());
        assertEquals(1, content.usedFor().size());
        assertEquals(0, content.sources().size());
        assertNull(content.costs());
    }

    @Test
    void readsTheSecondPartWithoutASummaryAndJoinsItToTheFirst() {
        EtfTypeAnalysisContent first = parser.parse("{\"summary\":\"Gold ETFs.\",\"risks\":[{\"title\":\"Price\",\"level\":\"HIGH\"}]}");
        EtfTypeAnalysisContent second = parser.parseExtra("""
                {"lifeCycle":{"stage":"mature","nature":"hedge","reasoning":"Old asset"},
                 "performance":{"asOf":"2026-11","returns":[{"period":"1Y","categoryPercent":20,"benchmarkPercent":null},{"period":""}],
                                "risk":[{"label":"Volatility","value":"15%"}],"notes":""},
                 "calendarYears":[{"year":2025,"percent":27},{"year":null,"percent":1}],
                 "valuation":{"assessment":"stretched","metrics":[],"reasoning":""},
                 "worstEtfs":[{"name":"Tiny gold","symbol":"TG","reason":"Low volume"}],
                 "indices":[{"name":"Gold spot"}]}
                """);

        EtfTypeAnalysisContent joined = first.withExtraSections(second);

        assertEquals("Gold ETFs.", joined.summary());
        assertEquals(1, joined.risks().size());
        assertEquals("MATURE", joined.lifeCycle().stage());
        assertEquals("HEDGE", joined.lifeCycle().nature());
        assertEquals(1, joined.performance().returns().size());
        assertNull(joined.performance().returns().get(0).benchmarkPercent());
        assertEquals(1, joined.calendarYears().size());
        assertEquals("UNCLEAR", joined.valuation().assessment());
        assertEquals(1, joined.worstEtfs().size());
        assertEquals(1, joined.indices().size());
        assertTrue(first.indices().isEmpty());
        assertNull(first.lifeCycle());
    }

    @Test
    void readsTheStocksAndAcceptsATypeThatHoldsNone() {
        List<StockRow> stocks = parser.parseStocks(
                "{\"stocks\":[{\"name\":\"Big Co\",\"capSize\":\"large\",\"weightPercent\":8},{\"name\":\"\"}]}");

        EtfTypeAnalysisContent joined = parser.parse("{\"summary\":\"Banks.\"}").withStocks(stocks);

        assertEquals(1, joined.stocks().size());
        assertEquals("LARGE", joined.stocks().get(0).capSize());
        assertTrue(parser.parseStocks("{\"stocks\":[]}").isEmpty());
        assertThrows(AiProviderException.class, () -> parser.parseStocks("not json"));
    }

    @Test
    void rejectsAnAnswerWithoutASummary() {
        assertThrows(AiProviderException.class, () -> parser.parse("{\"summary\":\" \"}"));
    }

    @Test
    void rejectsTextThatIsNotJsonWithoutQuotingIt() {
        AiProviderException exception = assertThrows(AiProviderException.class, () -> parser.parse("secret text"));

        assertEquals("The AI answer was not valid analysis data", exception.getMessage());
        assertThrows(AiProviderException.class, () -> parser.parseExtra("secret text"));
    }
}
