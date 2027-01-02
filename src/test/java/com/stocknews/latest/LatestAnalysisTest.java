package com.stocknews.latest;

import com.stocknews.ai.AiProvider;
import com.stocknews.ai.SavedAnalysis;
import com.stocknews.common.model.SectorMarket;
import com.stocknews.crypto.CryptoAnalysis;
import com.stocknews.crypto.CryptoAnalysisRepository;
import com.stocknews.etf.EtfAnalysis;
import com.stocknews.etf.EtfAnalysisRepository;
import com.stocknews.etf.EtfTypeAnalysis;
import com.stocknews.etf.EtfTypeAnalysisRepository;
import com.stocknews.ipo.IpoAnalysis;
import com.stocknews.ipo.IpoAnalysisRepository;
import com.stocknews.latest.LatestAnalysis.Kind;
import com.stocknews.research.ResearchStore;
import com.stocknews.research.UsIndustryAnalysis;
import com.stocknews.research.UsResearchIndustry;
import com.stocknews.research.UsResearchSector;
import com.stocknews.research.UsSectorAnalysis;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(LatestAnalysisController.class)
@Import(LatestAnalysisService.class)
class LatestAnalysisTest {
    private static final String CONTENT = "{\"summary\":\"Short.\",\"verdict\":{\"attractiveness\":\"HIGH\",\"riskLevel\":\"LOW\"},"
            + "\"risks\":[]}";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private LatestAnalysisService latestAnalysisService;
    @MockitoBean
    private EtfTypeAnalysisRepository etfTypeAnalysisRepository;
    @MockitoBean
    private EtfAnalysisRepository etfAnalysisRepository;
    @MockitoBean
    private CryptoAnalysisRepository cryptoAnalysisRepository;
    @MockitoBean
    private IpoAnalysisRepository ipoAnalysisRepository;
    @MockitoBean
    private ResearchStore researchStore;

    @Test
    void mixesTypesAndEtfsNewestFirst() throws Exception {
        EtfTypeAnalysis type = saved(new EtfTypeAnalysis(), "2026-12-01T00:00:00Z", CONTENT);
        type.setTypeName("Sample Type");
        EtfAnalysis etf = saved(new EtfAnalysis(), "2026-12-02T00:00:00Z", CONTENT);
        etf.setSymbol("AAA");
        when(etfTypeAnalysisRepository.findTop40ByMarketOrderByGeneratedAtDesc(SectorMarket.INDIA)).thenReturn(List.of(type));
        when(etfAnalysisRepository.findTop40ByMarketOrderByGeneratedAtDesc(SectorMarket.INDIA)).thenReturn(List.of(etf));

        mvc.perform(get("/api/analyses/latest").param("area", "ETFS").param("market", "INDIA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].kind").value("ETF"))
                .andExpect(jsonPath("$[0].key").value("AAA"))
                .andExpect(jsonPath("$[1].key").value("Sample Type"))
                .andExpect(jsonPath("$[1].attractiveness").value("HIGH"))
                .andExpect(jsonPath("$[1].riskLevel").value("LOW"))
                .andExpect(jsonPath("$[1].summary").value("Short."));
    }

    @Test
    void listsASubjectOnceAndLeavesOutWhatCannotBeRead() {
        IpoAnalysis older = saved(new IpoAnalysis(), "2026-12-01T00:00:00Z", CONTENT);
        older.setIpoKey("sample-ipo");
        IpoAnalysis newer = saved(new IpoAnalysis(), "2026-12-03T00:00:00Z", CONTENT);
        newer.setIpoKey("sample-ipo");
        IpoAnalysis broken = saved(new IpoAnalysis(), "2026-12-04T00:00:00Z", "not json");
        broken.setIpoKey("broken-ipo");
        when(ipoAnalysisRepository.findTop40ByMarketOrderByGeneratedAtDesc(SectorMarket.US))
                .thenReturn(List.of(broken, newer, older));

        assertThat(latestAnalysisService.listLatestAnalyses(AnalysisArea.IPOS, SectorMarket.US, 6))
                .extracting(LatestAnalysis::key, LatestAnalysis::generatedAt)
                .containsExactly(tuple("sample-ipo", newer.getGeneratedAt()));
    }

    @Test
    void tellsCoinsFromGroups() {
        CryptoAnalysis coin = saved(new CryptoAnalysis(), "2026-12-02T00:00:00Z", CONTENT);
        coin.setSubjectKey("coin:BTC");
        coin.setSubjectName("Bitcoin");
        CryptoAnalysis group = saved(new CryptoAnalysis(), "2026-12-01T00:00:00Z", CONTENT);
        group.setSubjectKey("group:meme coins");
        group.setSubjectName("Meme coins");
        when(cryptoAnalysisRepository.findTop40ByOrderByGeneratedAtDesc()).thenReturn(List.of(coin, group));

        assertThat(latestAnalysisService.listLatestAnalyses(AnalysisArea.CRYPTO, SectorMarket.US, 6))
                .extracting(LatestAnalysis::kind, LatestAnalysis::key)
                .containsExactly(tuple(Kind.COIN, "BTC"), tuple(Kind.GROUP, "Meme coins"));
        assertThat(latestAnalysisService.listLatestAnalyses(AnalysisArea.CRYPTO, SectorMarket.US, 1)).hasSize(1);
    }

    @Test
    void namesTheSectorOfAnIndustryAndLeavesOutRemovedOnes() {
        UsResearchSector sector = new UsResearchSector();
        sector.setId(4);
        sector.setName("Sample Sector");
        UsResearchIndustry industry = new UsResearchIndustry();
        industry.setId(17);
        industry.setSectorId(4);
        industry.setName("Sample Industry");
        UsSectorAnalysis ofSector = saved(new UsSectorAnalysis(), "2026-12-01T00:00:00Z",
                "{\"summary\":\"S\",\"outlook\":{\"verdict\":{\"attractiveness\":\"MEDIUM\"}}}");
        ofSector.setSectorId(4);
        UsSectorAnalysis ofRemoved = saved(new UsSectorAnalysis(), "2026-12-05T00:00:00Z", CONTENT);
        ofRemoved.setSectorId(99);
        UsIndustryAnalysis ofIndustry = saved(new UsIndustryAnalysis(), "2026-12-02T00:00:00Z", "{\"summary\":\"I\"}");
        ofIndustry.setIndustryId(17);
        doReturn(List.of(sector)).when(researchStore).findSectors(SectorMarket.US);
        doReturn(List.of(ofRemoved, ofSector)).when(researchStore).findNewestAnalyses(SectorMarket.US);
        doReturn(List.of(ofIndustry)).when(researchStore).findNewestIndustryAnalyses(SectorMarket.US);
        doReturn(List.of(industry)).when(researchStore).findIndustriesById(SectorMarket.US, List.of(17));

        assertThat(latestAnalysisService.listLatestAnalyses(AnalysisArea.SECTORS, SectorMarket.US, 6))
                .extracting(LatestAnalysis::kind, LatestAnalysis::key, LatestAnalysis::sectorName, LatestAnalysis::attractiveness)
                .containsExactly(tuple(Kind.INDUSTRY, "17", "Sample Sector", null), tuple(Kind.SECTOR, "4", null, "MEDIUM"));
    }

    @Test
    void refusesAnUnknownAreaAndTooMany() throws Exception {
        mvc.perform(get("/api/analyses/latest").param("area", "BONDS")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/analyses/latest").param("area", "ETFS").param("limit", "21")).andExpect(status().isBadRequest());
    }

    private static <T extends SavedAnalysis> T saved(T analysis, String generatedAt, String content) {
        analysis.setProvider(AiProvider.GEMINI);
        analysis.setModel("sample");
        analysis.setContent(content);
        analysis.setGeneratedAt(Instant.parse(generatedAt));
        return analysis;
    }
}
