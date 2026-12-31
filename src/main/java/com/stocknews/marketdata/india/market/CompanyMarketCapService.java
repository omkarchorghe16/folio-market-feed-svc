package com.stocknews.marketdata.india.market;

import com.stocknews.common.config.CacheConfig;
import com.stocknews.common.model.CompanyMarketCapSource;
import com.stocknews.common.model.CompanyMarketCaps;
import com.stocknews.marketdata.india.nse.NseDailyStats;
import com.stocknews.marketdata.india.nse.NseDailyStatsRepository;
import com.stocknews.marketdata.symbols.ListedSymbolRow;
import com.stocknews.marketdata.symbols.ListedSymbolService;
import com.stocknews.marketdata.symbols.SymbolMarket;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Joins the symbol lists (names) with NSE's daily file (market values); no provider is called. */
@Service
@RequiredArgsConstructor
public class CompanyMarketCapService implements CompanyMarketCapSource {
    /**
     * Names that fund portfolios still use for a company that was renamed, with its NSE symbol today (checked by ISIN). A company
     * that shows as "size not known" on the Portfolio page although it is listed belongs here.
     */
    private static final Map<String, String> SYMBOL_BY_FORMER_NAME = Map.ofEntries(
            Map.entry("Akzo Nobel India", "JSWDULUX"),
            Map.entry("Amara Raja Batteries", "ARE&M"),
            Map.entry("Ami Organics", "ACUTAAS"),
            Map.entry("Affle (India)", "AFFLE"),
            Map.entry("Aster DM Healthcare", "ASTERDM"),
            Map.entry("Century Textiles & Industries", "ABREL"),
            Map.entry("Deepak Fertilisers & Petrochemicals Corporation", "DEEPAKFERT"),
            Map.entry("GMR Airports Infrastructure", "GMRAIRPORT"),
            Map.entry("Gujarat Gas", "GUJENERGY"),
            Map.entry("HBL Power Systems", "HBLENGINE"),
            Map.entry("IIFL Wealth Management", "360ONE"),
            Map.entry("ITD Cementation India", "CEMPRO"),
            Map.entry("Jindal Steel & Power", "JINDALSTEL"),
            Map.entry("Kalpataru Power Transmission", "KPIL"),
            Map.entry("KPR Mills", "KPRMILL"),
            Map.entry("L&T Finance Holdings", "LTF"),
            Map.entry("LTIMindtree", "LTM"),
            Map.entry("Macrotech Developers", "LODHA"),
            Map.entry("Mahindra CIE Automotive", "CIEINDIA"),
            Map.entry("PVR", "PVRINOX"),
            Map.entry("Sagility India", "SAGILITY"),
            Map.entry("SBI Cards & Payments Services", "SBICARD"),
            Map.entry("Schloss Bangalore", "THELEELA"),
            Map.entry("Shriram Pistons & Rings", "SHRIPISTON"),
            Map.entry("Shriram Transport Finance Company", "SHRIRAMFIN"),
            Map.entry("Sky Gold", "SKYGOLD"),
            Map.entry("Suven Pharmaceuticals", "COHANCE"),
            Map.entry("Tips Industries", "TIPSMUSIC"),
            Map.entry("Titagarh Wagons", "TITAGARH"),
            Map.entry("Welspun India", "WELSPUNLIV"),
            Map.entry("Zinka Logistics Solutions", "BLACKBUCK"),
            Map.entry("Zomato", "ETERNAL"));

    private final ListedSymbolService listedSymbolService;
    private final NseDailyStatsRepository nseDailyStatsRepository;

    /** Kept for a while, because it reads every listed company and the values change once a day. */
    @Override
    @Cacheable(cacheNames = CacheConfig.COMPANY_MARKET_CAPS, unless = "#result.rupeesByNameKey().isEmpty()")
    public CompanyMarketCaps findMarketCaps() {
        List<ListedSymbolRow> companies = listedSymbolService.findSymbols(SymbolMarket.INDIA).stream()
                .filter(row -> !row.etf() && row.name() != null)
                .toList();
        Map<String, BigDecimal> rupeesBySymbol = nseDailyStatsRepository.findAll().stream()
                .filter(stats -> stats.getMarketCap() != null)
                .collect(Collectors.toMap(NseDailyStats::getSymbol, NseDailyStats::getMarketCap));

        Map<String, BigDecimal> rupeesByNameKey = new HashMap<>();
        SYMBOL_BY_FORMER_NAME.forEach((name, symbol) -> addIfKnown(rupeesByNameKey, name, rupeesBySymbol.get(symbol)));
        // After the former names: a company that carries such a name today is meant itself.
        companies.forEach(company -> addIfKnown(rupeesByNameKey, company.name(), rupeesBySymbol.get(company.symbol())));
        return new CompanyMarketCaps(Map.copyOf(rupeesByNameKey));
    }

    private static void addIfKnown(Map<String, BigDecimal> rupeesByNameKey, String name, BigDecimal rupees) {
        if (rupees != null) {
            rupeesByNameKey.put(CompanyMarketCaps.nameKey(name), rupees);
        }
    }
}
