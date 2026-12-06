package com.stocknews.ipo;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.ai.AiProviderException;
import com.stocknews.dto.IpoAnalysisContent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class IpoAnalysisParserTest {
    private final IpoAnalysisParser parser = new IpoAnalysisParser(new ObjectMapper());

    @Test
    void leavesOutUnusableEntriesAndFixesUnknownLevels() {
        IpoAnalysisContent content = parser.parse("""
                {"summary":"A maker of pumps.","extra":1,
                 "highlights":[{"label":"Revenue","value":"INR 120 crore"},{"label":"","value":"x"},null],
                 "useOfProceeds":[{"purpose":"Repay debt","sharePercent":40},{"purpose":"Plant","sharePercent":150}],
                 "risks":[{"title":"Customer concentration","level":"severe"},{"title":" "}],
                 "valuation":{"assessment":"cheap","reasoning":"Below peers"},
                 "verdict":{"riskLevel":"very_high","suitedFor":"Experienced investors"},
                 "redFlags":["Promoter selling",""],
                 "checklist":null}
                """);

        assertEquals(1, content.highlights().size());
        assertEquals(40.0, content.useOfProceeds().get(0).sharePercent());
        assertNull(content.useOfProceeds().get(1).sharePercent());
        assertEquals(1, content.risks().size());
        assertEquals("MEDIUM", content.risks().get(0).level());
        assertEquals("UNCLEAR", content.valuation().assessment());
        assertEquals("VERY_HIGH", content.verdict().riskLevel());
        assertEquals(1, content.redFlags().size());
        assertEquals(0, content.checklist().size());
    }

    @Test
    void rejectsAnAnswerWithoutASummary() {
        assertThrows(AiProviderException.class, () -> parser.parse("{\"summary\":\" \"}"));
    }

    @Test
    void rejectsTextThatIsNotJsonWithoutQuotingIt() {
        AiProviderException exception = assertThrows(AiProviderException.class, () -> parser.parse("secret text"));

        assertEquals("The AI answer was not valid analysis data", exception.getMessage());
    }
}
