package com.stocknews.marketdata.us.sec;

import com.stocknews.marketdata.us.sec.FundPortfolio.Company;
import org.springframework.stereotype.Component;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the two EDGAR answers: the list of a fund's filings (Atom) and its portfolio report (Form N-PORT, XML). */
@Component
class SecFundReportParser {
    private static final String HOLDING = "invstOrSec";
    /** Common and preferred shares. */
    private static final Set<String> SHARES = Set.of("EC", "EP");
    private static final Pattern FILING_FOLDER = Pattern.compile("/Archives/edgar/data/\\d+/\\d+/");
    private static final Pattern LEI = Pattern.compile("(?!0+$)[A-Z0-9]{20}");
    private static final Pattern CUSIP = Pattern.compile("(?!0+$)[A-Z0-9]{9}");
    private static final Pattern TICKER = Pattern.compile("(?!N/?A$)[A-Z][A-Z0-9.-]{0,9}");
    private static final int CUSIP_ISSUER_LENGTH = 6;

    /** The path of the newest filing's folder; empty when the fund has filed none. */
    Optional<String> findNewestFolder(byte[] atom) {
        XMLStreamReader reader = open(atom);
        try {
            while (reader.hasNext()) {
                if (reader.next() == XMLStreamConstants.START_ELEMENT && "filing-href".equals(reader.getLocalName())) {
                    Matcher folder = FILING_FOLDER.matcher(reader.getElementText());
                    if (folder.find()) {
                        return Optional.of(folder.group());
                    }
                }
            }
            return Optional.empty();
        } catch (XMLStreamException exception) {
            throw new SecSourceException("The SEC's list of filings could not be read", exception);
        }
    }

    FundPortfolio parsePortfolio(byte[] report) {
        XMLStreamReader reader = open(report);
        List<Company> companies = new ArrayList<>();
        LocalDate reportDate = null;
        try {
            while (reader.hasNext()) {
                if (reader.next() != XMLStreamConstants.START_ELEMENT) {
                    continue;
                }
                if ("repPdDate".equals(reader.getLocalName())) {
                    reportDate = LocalDate.parse(reader.getElementText().trim());
                } else if (HOLDING.equals(reader.getLocalName())) {
                    toCompany(readHolding(reader)).ifPresent(companies::add);
                }
            }
        } catch (XMLStreamException | DateTimeException exception) {
            throw new SecSourceException("The fund's report could not be read", exception);
        }
        if (reportDate == null) {
            throw new SecSourceException("The fund's report has no date", null);
        }
        companies.sort(Comparator.comparing(Company::weightPercent).reversed());
        return new FundPortfolio(reportDate, List.copyOf(companies));
    }

    /** The first text of every element inside one holding, and the value of its ticker. */
    private static Map<String, String> readHolding(XMLStreamReader reader) throws XMLStreamException {
        Map<String, String> values = new HashMap<>();
        String element = "";
        while (reader.hasNext()) {
            int event = reader.next();
            if (event == XMLStreamConstants.END_ELEMENT) {
                if (HOLDING.equals(reader.getLocalName())) {
                    return values;
                }
                element = "";
            } else if (event == XMLStreamConstants.START_ELEMENT) {
                element = reader.getLocalName();
                String value = reader.getAttributeValue(null, "value");
                if ("ticker".equals(element) && value != null) {
                    values.putIfAbsent(element, value.trim());
                }
            } else if (event == XMLStreamConstants.CHARACTERS && !element.isEmpty() && !reader.isWhiteSpace()) {
                values.putIfAbsent(element, reader.getText().trim());
            }
        }
        return values;
    }

    private static Optional<Company> toCompany(Map<String, String> holding) {
        BigDecimal weight = toNumber(holding.get("pctVal"));
        String name = holding.getOrDefault("name", "");
        if (name.isBlank() || "N/A".equalsIgnoreCase(name)) {
            name = holding.getOrDefault("title", "");
        }
        boolean isShare = SHARES.contains(holding.getOrDefault("assetCat", ""))
                && !"Short".equalsIgnoreCase(holding.get("payoffProfile"));
        if (!isShare || weight == null || weight.signum() <= 0 || name.isBlank()) {
            return Optional.empty();
        }
        List<String> ids = new ArrayList<>();
        addId(ids, "TICKER:", holding.get("ticker"), TICKER);
        addId(ids, "LEI:", holding.get("lei"), LEI);
        addId(ids, "CUSIP:", holding.get("cusip"), CUSIP);
        ids.replaceAll(id -> id.startsWith("CUSIP:") ? id.substring(0, "CUSIP:".length() + CUSIP_ISSUER_LENGTH) : id);
        return Optional.of(new Company(name, List.copyOf(ids), weight));
    }

    private static void addId(List<String> ids, String kind, String value, Pattern pattern) {
        String id = value == null ? "" : value.toUpperCase(Locale.ROOT);
        if (pattern.matcher(id).matches()) {
            ids.add(kind + id);
        }
    }

    private static BigDecimal toNumber(String text) {
        try {
            return text == null ? null : new BigDecimal(text);
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    /** Without DTDs and outside entities, so that a document cannot make this service read anything else. */
    private static XMLStreamReader open(byte[] xml) {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLInputFactory.IS_COALESCING, true);
        try {
            return factory.createXMLStreamReader(new ByteArrayInputStream(xml));
        } catch (XMLStreamException exception) {
            throw new SecSourceException("The SEC's answer is not XML", exception);
        }
    }
}
