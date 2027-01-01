package com.stocknews.research;

import com.stocknews.common.model.SectorMarket;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/research/sectors/{sectorId}/industries")
@RequiredArgsConstructor
@Tag(name = "Sector research", description = "Sector lists and AI sector analyses")
public class ResearchIndustryController {
    private final ResearchIndustryService researchIndustryService;

    @GetMapping
    @Operation(summary = "List the industries of a sector, A to Z",
            description = "The industries that can be analysed on their own below the sector on the Sectors page.")
    public List<ResearchIndustryResponse> listIndustries(@PathVariable Integer sectorId,
            @RequestParam SectorMarket market) {
        return researchIndustryService.listIndustries(sectorId, market);
    }

    @PostMapping
    @Operation(summary = "Add a missing industry to a sector",
            description = "Admin only: needs the access token of an admin (401 without a valid one, 403 for anyone else). Industries are shared by all users and cannot be changed or removed. 409 when it exists; 422 when an AI check says the name is not a real industry; 503 when it could not be checked now.")
    public ResponseEntity<ResearchIndustryResponse> createIndustry(@PathVariable Integer sectorId,
            @Valid @RequestBody ResearchIndustryRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(researchIndustryService.createIndustry(sectorId, request));
    }
}
