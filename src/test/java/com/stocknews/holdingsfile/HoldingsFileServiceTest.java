package com.stocknews.holdingsfile;

import com.stocknews.ai.AiApiCall;
import com.stocknews.ai.AiApiCallRepository;
import com.stocknews.ai.AiProvider;
import com.stocknews.ai.AiProviderChoice;
import com.stocknews.ai.AiProviderException;
import com.stocknews.ai.AiRequestRunner;
import com.stocknews.ai.AiSetting;
import com.stocknews.ai.AiSettingRepository;
import com.stocknews.ai.ResearchProperties;
import com.stocknews.ai.SectorAnalysisAnswer;
import com.stocknews.ai.SectorAnalysisClient;
import com.stocknews.ai.SectorAnalysisPart;
import com.stocknews.ai.SectorAnalysisPrompt;
import com.stocknews.common.exception.ResearchRejectedException;
import com.stocknews.holdingsfile.HoldingsFileResult.Holding;
import com.stocknews.marketdata.symbols.ListedSymbolRow;
import com.stocknews.marketdata.symbols.ListedSymbolService;
import com.stocknews.marketdata.symbols.SymbolMarket;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HoldingsFileServiceTest {
    private static final byte[] CSV = "Symbol,Quantity\nCHIP,10\n".getBytes(StandardCharsets.UTF_8);
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 13, 10};
    private static final String ANSWER = """
            {"holdings":[
              {"symbol":"chpmkr","name":"CHIP MAKER LTD.","isin":"ine002a01018","assetType":"STOCK","quantity":10,"averageCost":null,"invested":1005},
              {"symbol":"NSE:BANK-EQ","name":"Bank","isin":null,"assetType":"STOCK","quantity":1,"averageCost":100,"invested":null},
              {"symbol":"BANK","name":"Bank","isin":null,"assetType":"STOCK","quantity":3,"averageCost":200,"invested":null},
              {"symbol":"CODE","name":"Gold Fund ETF","isin":null,"assetType":"STOCK","quantity":-5,"averageCost":12.3456789,"invested":null},
              {"symbol":null,"name":"Unknown Company","isin":null,"assetType":"ETF","quantity":null,"averageCost":null,"invested":500},
              {"symbol":"SOLD","name":"Sold","isin":null,"assetType":"STOCK","quantity":0,"averageCost":1,"invested":0},
              {"symbol":"","name":"","isin":null,"assetType":"STOCK","quantity":1,"averageCost":1,"invested":1}],
             "notes":" Left out one mutual fund. "}""";

    private final ObjectMapper mapper = JsonMapper.builderWithJackson2Defaults().build();
    private final AiSettingRepository settings = mock(AiSettingRepository.class);
    private final AiApiCallRepository calls = mock(AiApiCallRepository.class);
    private final ListedSymbolService symbols = mock(ListedSymbolService.class);
    private final FakeClient gemini = new FakeClient(AiProvider.GEMINI, true);
    private final FakeClient groq = new FakeClient(AiProvider.GROQ, false);
    private HoldingsFileService service;

    private static final class FakeClient implements SectorAnalysisClient {
        private final AiProvider provider;
        private final boolean pictures;
        private final List<SectorAnalysisPrompt> asked = new ArrayList<>();
        private Function<SectorAnalysisPrompt, String> answer = prompt -> ANSWER;

        FakeClient(AiProvider provider, boolean pictures) {
            this.provider = provider;
            this.pictures = pictures;
        }

        @Override
        public AiProvider provider() {
            return provider;
        }

        @Override
        public boolean isConfigured() {
            return true;
        }

        @Override
        public List<SectorAnalysisPart> parts() {
            return List.of(SectorAnalysisPart.CORE);
        }

        @Override
        public boolean readsPictures() {
            return pictures;
        }

        @Override
        public SectorAnalysisAnswer fetchAnalysis(SectorAnalysisPrompt prompt) {
            asked.add(prompt);
            return new SectorAnalysisAnswer("model", answer.apply(prompt));
        }
    }

    @BeforeEach
    void setUp() {
        when(symbols.findSymbols(any())).thenReturn(List.of(
                new ListedSymbolRow("CHIPMAKER", "Chip Maker Limited", false, "NSE", "EQ", "INE002A01018"),
                new ListedSymbolRow("BANK", "Bank of Tests Limited", false, "NSE", "EQ", "INE003A01011"),
                new ListedSymbolRow("CODE", "Code Limited", false, "NSE", "EQ", "INE004A01019"),
                new ListedSymbolRow("GOLDETF", "Gold Fund ETF", true, "NSE", "EQ", "INF005A01012")));
        service = new HoldingsFileService(new HoldingsFileSwitches(settings), new HoldingsFileReader(),
                new HoldingsFilePromptFactory(mapper), new HoldingsFileParser(mapper), symbols,
                new AiRequestRunner(List.of(groq, gemini), calls, new ResearchProperties()));
    }

    private ResearchRejectedException refused(byte[] file, AiProviderChoice choice) {
        return assertThrows(ResearchRejectedException.class, () -> service.analyze(SymbolMarket.INDIA, file, List.of(), choice));
    }

    @Test
    void findsEachHoldingInTheSymbolListAndPutsTheSameOnesTogether() {
        HoldingsFileResult result = service.analyze(SymbolMarket.INDIA, CSV, List.of(), AiProviderChoice.AUTO);

        assertEquals(List.of(
                new Holding("CHIPMAKER", "Chip Maker Limited", "STOCK", new BigDecimal("10"), new BigDecimal("100.5"), true),
                new Holding("BANK", "Bank of Tests Limited", "STOCK", new BigDecimal("4"), new BigDecimal("175"), true),
                new Holding("GOLDETF", "Gold Fund ETF", "ETF", null, new BigDecimal("12.345679"), true),
                new Holding("", "Unknown Company", "ETF", null, null, false)), result.holdings());
        assertEquals("Left out one mutual fund.", result.notes());
        assertEquals(HoldingsFileType.CSV, result.fileType());
        assertTrue(gemini.asked.getFirst().request().endsWith("The file:\nSymbol\tQuantity\nCHIP\t10\n"));
        assertNull(gemini.asked.getFirst().attachment());
        verify(calls).save(any(AiApiCall.class));
    }

    @Test
    void asksOnlyAProviderThatReadsPicturesForAPicture() {
        gemini.answer = prompt -> {
            throw AiProviderException.rateLimit("Gemini limit reached", null, null);
        };
        ResearchRejectedException refusal = refused(PNG, AiProviderChoice.AUTO);
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, refusal.getStatus());
        assertTrue(refusal.getMessage().contains("Groq cannot read pictures"));
        assertEquals("image/png", gemini.asked.getFirst().attachment().mimeType());
        assertTrue(groq.asked.isEmpty());

        // Gemini is paused now; a short text goes to Groq, a long one does not.
        assertEquals(AiProvider.GROQ, service.analyze(SymbolMarket.INDIA, CSV, List.of(), AiProviderChoice.AUTO).provider());
        byte[] longFile = "Symbol,Quantity\n".concat("CHIP,10\n".repeat(1_000)).getBytes(StandardCharsets.UTF_8);
        assertTrue(refused(longFile, AiProviderChoice.AUTO).getMessage().contains("too long for Groq"));
        assertEquals(1, gemini.asked.size());
    }

    @Test
    void refusesATypeThatIsSwitchedOffAndAFileThatIsNone() {
        when(settings.findById("holdings-file.csv.enabled")).thenReturn(Optional.of(new AiSetting("x", "false")));
        ResearchRejectedException off = refused(CSV, AiProviderChoice.AUTO);
        assertEquals(HttpStatus.UNSUPPORTED_MEDIA_TYPE, off.getStatus());
        assertEquals("CSV files are switched off. Use Excel, PDF, Screenshot, Photo.", off.getMessage());
        assertEquals(HttpStatus.UNSUPPORTED_MEDIA_TYPE, refused(new byte[] {0, 1}, AiProviderChoice.AUTO).getStatus());
        assertTrue(gemini.asked.isEmpty());
    }

    @Test
    void anUnusableAnswerIsRefusedWithoutQuotingIt() {
        gemini.answer = prompt -> "my secret";
        String message = refused(CSV, AiProviderChoice.GEMINI).getMessage();
        assertEquals("Gemini: The AI answer was not a list of holdings.", message);
    }
}
