package com.stocknews.research;

import com.stocknews.common.model.SectorMarket;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/research/sectors")
@RequiredArgsConstructor
@Tag(name = "Sector research", description = "Sector lists and AI sector analyses")
public class ResearchSectorController {
    private final ResearchSectorService researchSectorService;

    @GetMapping
    @Operation(summary = "List the research sectors of one market, A to Z",
            description = "The sectors of the Sectors page, shared by all users.")
    public List<ResearchSectorResponse> listSectors(@RequestParam SectorMarket market) {
        return researchSectorService.listSectors(market);
    }

    @PostMapping
    @Operation(summary = "Add a missing sector to one market",
            description = "Admin only: needs the access token of an admin (401 without a valid one, 403 for anyone else). Sectors are shared by all users and cannot be renamed. 409 when the name exists; 422 when an AI check says the name is not a real sector or industry; 503 when the name could not be checked now.")
    public ResponseEntity<ResearchSectorResponse> createSector(@Valid @RequestBody ResearchSectorRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(researchSectorService.createSector(request));
    }

    @DeleteMapping("/{sectorId}")
    @Operation(summary = "Remove a sector of one market",
            description = "Admin only: needs the access token of an admin (401 without a valid one, 403 for anyone else). Removes "
                    + "the sector, its industries and every saved analysis of them, for all users. A built-in sector stays removed "
                    + "after a restart. 404 when the market has no such sector.")
    public ResponseEntity<Void> deleteSector(@PathVariable Integer sectorId, @RequestParam SectorMarket market) {
        researchSectorService.deleteSector(market, sectorId);
        return ResponseEntity.noContent().build();
    }
}
