package com.stocknews.holdingsfile;

import com.stocknews.ai.AiProviderChoice;
import com.stocknews.holdingsfile.HoldingsFileSwitches.TypeSwitch;
import com.stocknews.marketdata.symbols.SymbolMarket;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

@RestController
@RequestMapping("/api/ai/holdings-files")
@RequiredArgsConstructor
@Tag(name = "Holdings files", description = "Reads the holdings out of a broker's file with AI. Saves nothing.")
public class HoldingsFileController {
    private final HoldingsFileService holdingsFileService;
    private final HoldingsFileSwitches switches;

    public record SwitchUpdate(@NotNull Boolean enabled) {
    }

    @PostMapping(path = "/{market:us|india}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Read the holdings in a broker's file",
            description = "CSV, Excel, PDF, PNG, WebP or JPEG, up to 5 MB. Personal details that are recognised are taken out of the "
                    + "text before the AI gets it; 'ownName' (repeatable) names the person's own full names to take out as well. A "
                    + "picture or a scanned PDF goes to the AI as it is. Nothing is saved. 415 for a type that is switched off.")
    public HoldingsFileResult analyze(@PathVariable String market, @RequestPart("file") MultipartFile file,
            @RequestParam(name = "ownName", required = false) List<String> ownNames,
            @RequestParam(defaultValue = "AUTO") AiProviderChoice provider) throws IOException {
        return holdingsFileService.analyze(SymbolMarket.valueOf(market.toUpperCase(Locale.ROOT)), file.getBytes(),
                ownNames == null ? List.of() : ownNames, provider);
    }

    @GetMapping("/types")
    @Operation(summary = "The file types an import accepts",
            description = "CSV, Excel, PDF, screenshot and photo, each with its switch. The import popup of the "
                    + "Portfolio page offers only those that are on.")
    public List<TypeSwitch> types() {
        return switches.list();
    }

    @PutMapping("/types/{type}")
    @Operation(summary = "Accept a file type or not", description = "Admin only. Applies to the next file.")
    public List<TypeSwitch> updateType(@PathVariable HoldingsFileType type, @Valid @RequestBody SwitchUpdate update) {
        switches.setEnabled(type, update.enabled());
        return switches.list();
    }
}
