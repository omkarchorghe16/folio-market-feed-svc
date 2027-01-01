package com.stocknews.holdingsfile;

import com.stocknews.common.exception.ResearchRejectedException;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HoldingsFileReaderTest {
    private final HoldingsFileReader reader = new HoldingsFileReader();

    private HoldingsFileContent read(byte[] file) {
        return reader.read(HoldingsFileType.detect(file).orElseThrow(), file, List.of());
    }

    private static byte[] excel(Workbook workbook) throws IOException {
        try (workbook; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Holdings");
            sheet.createRow(0).createCell(0).setCellValue("Client ID: AB1234");
            Row titles = sheet.createRow(3);
            titles.createCell(0).setCellValue("Symbol");
            titles.createCell(1).setCellValue("Quantity");
            Row row = sheet.createRow(4);
            row.createCell(0).setCellValue("CHIP");
            row.createCell(1).setCellValue(12.5);
            workbook.createSheet("Hidden").createRow(0).createCell(0).setCellValue("secret");
            workbook.setSheetHidden(1, true);
            workbook.write(out);
            return out.toByteArray();
        }
    }

    static byte[] pdf(String password, String... lines) throws IOException {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                content.newLineAtOffset(40, 700);
                for (String line : lines) {
                    content.showText(line);
                    content.newLineAtOffset(0, -16);
                }
                content.endText();
            }
            if (password != null) {
                document.protect(new StandardProtectionPolicy(password, password, new AccessPermission()));
            }
            document.save(out);
            return out.toByteArray();
        }
    }

    @Test
    void tellsTheTypesApartByTheirContent() {
        assertEquals(Optional.of(HoldingsFileType.CSV), HoldingsFileType.detect("Symbol,Qty".getBytes(StandardCharsets.UTF_8)));
        assertEquals(Optional.of(HoldingsFileType.SCREENSHOT), HoldingsFileType.detect(new byte[] {(byte) 0x89, 'P', 'N', 'G', 13}));
        assertEquals(Optional.of(HoldingsFileType.SCREENSHOT),
                HoldingsFileType.detect("RIFF0000WEBPVP8 ".getBytes(StandardCharsets.US_ASCII)));
        assertEquals(Optional.of(HoldingsFileType.PHOTO), HoldingsFileType.detect(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1}));
        assertEquals(Optional.empty(), HoldingsFileType.detect("<html><table>".getBytes(StandardCharsets.UTF_8)));
        assertEquals(Optional.empty(), HoldingsFileType.detect(new byte[] {0, 1, 2}));
        assertEquals(Optional.empty(), HoldingsFileType.detect(new byte[0]));
    }

    @Test
    void readsBothExcelFormatsWithoutHiddenSheets() throws IOException {
        assertEquals("Symbol\tQuantity\nCHIP\t12.5\n\n", read(excel(new XSSFWorkbook())).text());
        assertEquals("Symbol\tQuantity\nCHIP\t12.5\n\n", read(excel(new HSSFWorkbook())).text());
    }

    @Test
    void readsThePdfTextAndSendsAScanAsItIs() throws IOException {
        HoldingsFileContent content = read(pdf(null, "Client ID: AB1234", "INE002A01018 CHIP MAKER LIMITED 10 1500.25",
                "INE009A01021 BANK OF TESTS LIMITED 20 300.10 and more"));
        assertTrue(content.text().contains("INE002A01018 CHIP MAKER LIMITED 10 1500.25"));
        assertFalse(content.text().contains("AB1234"));

        HoldingsFileContent scan = read(pdf(null));
        assertTrue(scan.isPicture());
        assertTrue(scan.attachment().isPdf());
    }

    @Test
    void saysWhatIsWrongWithAFile() throws IOException {
        byte[] locked = pdf("secret", "anything");
        assertTrue(assertThrows(ResearchRejectedException.class, () -> read(locked)).getMessage().contains("password"));
        byte[] broken = {'P', 'K', 3, 4, 9, 9};
        assertTrue(assertThrows(ResearchRejectedException.class, () -> read(broken)).getMessage().contains("could not be read"));
    }

    @Test
    void cutsALongFileAtALine() {
        HoldingsFileContent content = read("Symbol,Quantity\n".concat("CHIP,1\n".repeat(2_900)).getBytes(StandardCharsets.UTF_8));
        assertFalse(content.shortened());
        HoldingsFileContent longer = HoldingsFileContent.ofText("abc\ndef\nghi", 9);
        assertEquals("abc\ndef\n", longer.text());
        assertTrue(longer.shortened());
    }
}
