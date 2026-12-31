package com.stocknews.marketdata.us.sec;

import com.stocknews.marketdata.us.sec.FundPortfolio.Company;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class SecEdgarClientTest {
    private static final String FILINGS = "https://www.sec.gov/cgi-bin/browse-edgar?action=getcompany&CIK=S000000001"
            + "&type=NPORT-P&count=10&output=atom";

    private MockRestServiceServer server;
    private SecEdgarClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        SecProperties properties = new SecProperties();
        properties.setContactEmail("someone@example.com");
        client = new SecEdgarClient(builder.build(), properties, new SecFundReportParser());
    }

    @Test
    void readsTheFundNumberOfEveryTickerAndNamesTheContact() {
        server.expect(requestTo("https://www.sec.gov/files/company_tickers_mf.json"))
                .andExpect(header(HttpHeaders.USER_AGENT, "portfolio-app someone@example.com"))
                .andRespond(withSuccess("""
                        {"fields":["cik","seriesId","classId","symbol"],
                         "data":[[1,"S000000001","C000000001","TEST"],[2,"S000000002","C000000002",""]]}""",
                        MediaType.APPLICATION_JSON));

        assertThat(client.fetchSeriesBySymbol()).containsOnlyKeys("TEST").containsValue("S000000001");
    }

    @Test
    void readsTheSharesOfTheNewestReportLargestFirst() {
        server.expect(requestTo(FILINGS)).andRespond(withSuccess("""
                <?xml version="1.0" encoding="ISO-8859-1"?>
                <feed xmlns="http://www.w3.org/2005/Atom">
                 <entry><content type="text/xml"><filing-href>https://www.sec.gov/Archives/edgar/data/11/000000000026000002/0000000000-26-000002-index.htm</filing-href></content></entry>
                 <entry><content type="text/xml"><filing-href>https://www.sec.gov/Archives/edgar/data/11/000000000026000001/0000000000-26-000001-index.htm</filing-href></content></entry>
                </feed>""", MediaType.APPLICATION_ATOM_XML));
        server.expect(requestTo("https://www.sec.gov/Archives/edgar/data/11/000000000026000002/primary_doc.xml"))
                .andRespond(withSuccess("""
                        <?xml version="1.0" encoding="UTF-8"?>
                        <edgarSubmission xmlns="http://www.sec.gov/edgar/nport"><formData>
                         <genInfo><repPdEnd>2026-12-31</repPdEnd><repPdDate>2026-09-30</repPdDate></genInfo>
                         <invstOrSecs>
                          <invstOrSec><name>Sample &amp; Sons Inc</name><lei>N/A</lei><title>Sample</title><cusip>123456789</cusip>
                           <identifiers><isin value="US1234567890"/></identifiers><pctVal>4.5</pctVal>
                           <payoffProfile>Long</payoffProfile><assetCat>EC</assetCat></invstOrSec>
                          <invstOrSec><name>N/A</name><lei>ABCDEFGHIJ0123456789</lei><title>Chips Ltd</title><cusip>000000000</cusip>
                           <identifiers><ticker value="CHIP"/></identifiers><pctVal>7.25</pctVal>
                           <payoffProfile>Long</payoffProfile><assetCat>EC</assetCat></invstOrSec>
                          <invstOrSec><name>A swap</name><pctVal>9</pctVal><assetCat>DE</assetCat></invstOrSec>
                          <invstOrSec><name>Sold short</name><pctVal>1</pctVal><payoffProfile>Short</payoffProfile><assetCat>EC</assetCat></invstOrSec>
                         </invstOrSecs></formData></edgarSubmission>""", MediaType.APPLICATION_XML));

        FundPortfolio portfolio = client.fetchPortfolio("S000000001");

        assertThat(portfolio.reportDate()).isEqualTo(LocalDate.of(2026, 9, 30));
        assertThat(portfolio.companies()).containsExactly(
                new Company("Chips Ltd", List.of("TICKER:CHIP", "LEI:ABCDEFGHIJ0123456789"), new BigDecimal("7.25")),
                new Company("Sample & Sons Inc", List.of("CUSIP:123456"), new BigDecimal("4.5")));
    }

    @Test
    void hasNoPortfolioWithoutAFilingAndFailsWhenRefused() {
        server.expect(requestTo(FILINGS)).andRespond(withSuccess("<feed/>", MediaType.APPLICATION_ATOM_XML));
        server.expect(requestTo(FILINGS)).andRespond(withStatus(HttpStatus.FORBIDDEN));
        server.expect(requestTo(FILINGS)).andRespond(withSuccess("<html><p>", MediaType.TEXT_HTML));

        assertThat(client.fetchPortfolio("S000000001")).isEqualTo(FundPortfolio.NONE);
        assertThatThrownBy(() -> client.fetchPortfolio("S000000001")).isInstanceOf(SecSourceException.class);
        assertThatThrownBy(() -> client.fetchPortfolio("S000000001")).isInstanceOf(SecSourceException.class);
    }
}
