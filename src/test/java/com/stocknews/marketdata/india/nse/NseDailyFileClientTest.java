package com.stocknews.marketdata.india.nse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class NseDailyFileClientTest {
    private static final LocalDate DAY = LocalDate.of(2026, 12, 4);
    private static final String PRICES_URL =
            "https://nsearchives.nseindia.com/products/content/sec_bhavdata_full_04122026.csv";
    private static final String ZIP_URL =
            "https://nsearchives.nseindia.com/archives/equities/bhavcopy/pr/PR041226.zip";

    private final NseProperties properties = new NseProperties();
    private MockRestServiceServer server;
    private NseDailyFileClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new NseDailyFileClient(builder.build(), properties);
    }

    @Test
    void putsTheDayInTheAddress() throws IOException {
        server.expect(requestTo(PRICES_URL)).andExpect(header(HttpHeaders.USER_AGENT, properties.getUserAgent()))
                .andRespond(withSuccess("SYMBOL", MediaType.TEXT_PLAIN));

        assertEquals(Optional.of("SYMBOL"), client.fetch(NseDailyFile.PRICES, DAY));
    }

    @Test
    void takesTheMarketCapFileOutOfTheZip() throws IOException {
        server.expect(requestTo(ZIP_URL)).andRespond(withSuccess(zip("mcap04122026.csv"), MediaType.APPLICATION_OCTET_STREAM));
        server.expect(requestTo(ZIP_URL)).andRespond(withSuccess(zip("other.csv"), MediaType.APPLICATION_OCTET_STREAM));

        assertEquals(Optional.of("content of mcap04122026.csv"), client.fetch(NseDailyFile.MARKET_CAP, DAY));
        assertThrows(IOException.class, () -> client.fetch(NseDailyFile.MARKET_CAP, DAY));
    }

    @Test
    void aMissingFileIsEmptyAndAnErrorIsAFailure() throws IOException {
        server.expect(requestTo(PRICES_URL)).andRespond(withStatus(HttpStatus.NOT_FOUND));
        server.expect(requestTo(PRICES_URL)).andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertEquals(Optional.empty(), client.fetch(NseDailyFile.PRICES, DAY));
        assertThrows(IOException.class, () -> client.fetch(NseDailyFile.PRICES, DAY));
    }

    private static byte[] zip(String wantedName) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (String name : new String[] {"readme.txt", wantedName}) {
                zip.putNextEntry(new ZipEntry(name));
                zip.write(("content of " + name).getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }
}
