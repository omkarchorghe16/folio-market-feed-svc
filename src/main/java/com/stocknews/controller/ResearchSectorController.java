package com.stocknews.controller;

import com.stocknews.dto.ResearchSectorRequest;
import com.stocknews.dto.ResearchSectorResponse;
import com.stocknews.model.SectorMarket;
import com.stocknews.service.ResearchSectorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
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
    @Operation(summary = "List the research sectors of one market, A to Z")
    public List<ResearchSectorResponse> listSectors(@RequestParam SectorMarket market) {
        return researchSectorService.listSectors(market);
    }

    @PostMapping
    @Operation(summary = "Add a missing sector to one market",
            description = "Sectors are shared by all users and cannot be changed or removed. 409 when the name exists.")
    public ResponseEntity<ResearchSectorResponse> createSector(@Valid @RequestBody ResearchSectorRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(researchSectorService.createSector(request));
    }
}
