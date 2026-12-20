package com.stocknews.sector;

import com.stocknews.common.config.CacheConfig;
import com.stocknews.common.exception.DuplicateResourceException;
import com.stocknews.common.exception.ResourceNotFoundException;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class StockService {

    private final StockRepository stockRepository;
    private final SectorRepository sectorRepository;

    public StockService(StockRepository stockRepository, SectorRepository sectorRepository) {
        this.stockRepository = stockRepository;
        this.sectorRepository = sectorRepository;
    }

    @CacheEvict(value = CacheConfig.STOCK_SYMBOLS, allEntries = true)
    @Transactional
    public StockResponse create(StockRequest request) {
        Sector sector = getSectorOrThrow(request.sectorId());
        String ticker = normalize(request.ticker());
        if (stockRepository.existsByTickerIgnoreCaseAndSectorId(ticker, sector.getId())) {
            throw new DuplicateResourceException(
                    ticker + " already exists in sector " + sector.getSectorName());
        }
        Stock stock = new Stock();
        stock.setTicker(ticker);
        stock.setSector(sector);
        return StockResponse.from(stockRepository.save(stock));
    }

    /** Adds many tickers to one sector; tickers already in that sector are skipped. */
    @CacheEvict(value = CacheConfig.STOCK_SYMBOLS, allEntries = true)
    @Transactional
    public BulkStockResponse createBulk(BulkStockRequest request) {
        Sector sector = getSectorOrThrow(request.sectorId());
        Set<String> tickers = new LinkedHashSet<>();
        request.tickers().forEach(t -> tickers.add(normalize(t)));

        List<StockResponse> created = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        for (String ticker : tickers) {
            if (stockRepository.existsByTickerIgnoreCaseAndSectorId(ticker, sector.getId())) {
                skipped.add(ticker);
                continue;
            }
            Stock stock = new Stock();
            stock.setTicker(ticker);
            stock.setSector(sector);
            created.add(StockResponse.from(stockRepository.save(stock)));
        }
        return new BulkStockResponse(created, skipped);
    }

    /** The list of all stocks and of one sector is cached; a search by ticker is not (its keys are unbounded). */
    @Cacheable(value = CacheConfig.STOCK_SYMBOLS, key = "#sectorId == null ? 'all' : #sectorId",
            condition = "#ticker == null || #ticker.isBlank()")
    @Transactional(readOnly = true)
    public List<StockResponse> find(Integer sectorId, String ticker) {
        List<Stock> stocks;
        if (sectorId != null && ticker != null && !ticker.isBlank()) {
            stocks = stockRepository.findByTickerIgnoreCaseAndSectorId(normalize(ticker), sectorId);
        } else if (sectorId != null) {
            stocks = stockRepository.findBySectorId(sectorId);
        } else if (ticker != null && !ticker.isBlank()) {
            stocks = stockRepository.findByTickerIgnoreCase(normalize(ticker));
        } else {
            stocks = stockRepository.findAll();
        }
        return stocks.stream().map(StockResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public StockResponse findById(Integer id) {
        return StockResponse.from(getOrThrow(id));
    }

    @CacheEvict(value = CacheConfig.STOCK_SYMBOLS, allEntries = true)
    @Transactional
    public StockResponse update(Integer id, StockRequest request) {
        Stock stock = getOrThrow(id);
        Sector sector = getSectorOrThrow(request.sectorId());
        String ticker = normalize(request.ticker());

        boolean changed = !stock.getTicker().equalsIgnoreCase(ticker)
                || !stock.getSector().getId().equals(sector.getId());
        if (changed && stockRepository.existsByTickerIgnoreCaseAndSectorId(ticker, sector.getId())) {
            throw new DuplicateResourceException(
                    ticker + " already exists in sector " + sector.getSectorName());
        }
        stock.setTicker(ticker);
        stock.setSector(sector);
        return StockResponse.from(stockRepository.save(stock));
    }

    @CacheEvict(value = CacheConfig.STOCK_SYMBOLS, allEntries = true)
    @Transactional
    public void delete(Integer id) {
        stockRepository.delete(getOrThrow(id));
    }

    private Stock getOrThrow(Integer id) {
        return stockRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Stock not found: " + id));
    }

    private Sector getSectorOrThrow(Integer sectorId) {
        return sectorRepository.findById(sectorId)
                .orElseThrow(() -> new ResourceNotFoundException("Sector not found: " + sectorId));
    }

    private String normalize(String ticker) {
        return ticker.trim().toUpperCase(Locale.ROOT);
    }
}
