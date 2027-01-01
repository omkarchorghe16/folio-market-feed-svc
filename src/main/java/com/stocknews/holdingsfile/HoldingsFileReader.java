package com.stocknews.holdingsfile;

import com.stocknews.ai.AiAttachment;
import com.stocknews.common.exception.ResearchRejectedException;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/** Turns a file into what the AI gets. Nothing of the file is saved or logged. */
@Component
@Slf4j
public class HoldingsFileReader {
    /** About 400 holdings; more would not fit the AI's answer either. */
    static final int MAX_TEXT = 60_000;
    private static final int MAX_ROWS = 3_000;
    private static final int MAX_COLUMNS = 60;
    private static final int MAX_PAGES = 60;
    /** A PDF with less text than this is a scan: pictures of pages. */
    private static final int MIN_PDF_TEXT = 80;
    private static final long MAX_UNPACKED_SHEET = 20L * 1024 * 1024;

    public HoldingsFileReader() {
        // An Excel file is a zip: a small one can unpack to something that fills the memory.
        ZipSecureFile.setMaxEntrySize(MAX_UNPACKED_SHEET);
    }

    /** One file at a time: unpacking one takes many times its size in memory. */
    synchronized HoldingsFileContent read(HoldingsFileType type, byte[] file, List<String> ownNames) {
        try {
            return switch (type) {
                case CSV -> text(PersonalDetails.clean(DelimitedText.read(file, MAX_ROWS), ownNames));
                case EXCEL -> text(readExcel(file, ownNames));
                case PDF -> readPdf(file, ownNames);
                case SCREENSHOT -> picture(HoldingsFileType.isWebp(file) ? "image/webp" : "image/png", file);
                case PHOTO -> picture("image/jpeg", file);
            };
        } catch (EncryptedDocumentException | InvalidPasswordException locked) {
            throw rejected("This file is protected with a password. Save a copy without one and try again.");
        } catch (ResearchRejectedException rejected) {
            throw rejected;
        } catch (IOException | RuntimeException broken) {
            // The message could quote the file, so only the type is logged.
            log.warn("A holdings file could not be read: type={} exceptionType={}", type, broken.getClass().getSimpleName());
            throw rejected("This " + type.label() + " file could not be read. Download it again, or try a CSV file.");
        }
    }

    private static HoldingsFileContent text(String text) {
        if (text.isBlank()) {
            throw rejected("No text was found in this file.");
        }
        return HoldingsFileContent.ofText(text, MAX_TEXT);
    }

    private static HoldingsFileContent picture(String mimeType, byte[] file) {
        return HoldingsFileContent.ofPicture(new AiAttachment(mimeType, Base64.getEncoder().encodeToString(file)));
    }

    private static HoldingsFileContent readPdf(byte[] file, List<String> ownNames) throws IOException {
        try (PDDocument document = Loader.loadPDF(file)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            stripper.setEndPage(MAX_PAGES);
            String text = stripper.getText(document);
            return text.strip().length() < MIN_PDF_TEXT ? picture("application/pdf", file)
                    : text(PersonalDetails.clean(text, ownNames));
        }
    }

    /** Every visible sheet, each cell as Excel shows it. */
    private static String readExcel(byte[] file, List<String> ownNames) throws IOException {
        StringBuilder text = new StringBuilder();
        DataFormatter formatter = new DataFormatter();
        // The result that Excel saved, not the formula.
        formatter.setUseCachedValuesForFormulaCells(true);
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(file))) {
            for (int index = 0; index < workbook.getNumberOfSheets(); index++) {
                if (!workbook.isSheetHidden(index) && !workbook.isSheetVeryHidden(index)) {
                    text.append(PersonalDetails.clean(readSheet(workbook.getSheetAt(index), formatter), ownNames)).append('\n');
                }
            }
        }
        return text.toString();
    }

    private static List<List<String>> readSheet(Sheet sheet, DataFormatter formatter) {
        List<List<String>> rows = new ArrayList<>();
        for (Row row : sheet) {
            if (rows.size() >= MAX_ROWS) {
                break;
            }
            List<String> cells = new ArrayList<>();
            for (int column = 0; column < Math.min(row.getLastCellNum(), MAX_COLUMNS); column++) {
                Cell cell = row.getCell(column);
                cells.add(cell == null ? "" : formatter.formatCellValue(cell).strip());
            }
            if (cells.stream().anyMatch(value -> !value.isEmpty())) {
                rows.add(cells);
            }
        }
        return rows;
    }

    private static ResearchRejectedException rejected(String message) {
        return new ResearchRejectedException(HttpStatus.BAD_REQUEST, message);
    }
}
