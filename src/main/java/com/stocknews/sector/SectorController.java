package com.stocknews.sector;

import com.stocknews.common.model.SectorMarket;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/sectors")
@Tag(name = "Sectors", description = "Manage stock sectors")
public class SectorController {

    private final SectorService sectorService;

    public SectorController(SectorService sectorService) {
        this.sectorService = sectorService;
    }

    @PostMapping
    @Operation(summary = "Create a sector",
            description = "market: US (default) or INDIA. A name of the other market is then offered for both.")
    public ResponseEntity<SectorResponse> create(@Valid @RequestBody SectorRequest request) {
        SectorResponse created = sectorService.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping
    @Operation(summary = "List sectors of both markets",
            description = "Every stock sector, whichever market it is offered for. Give market to get one market's "
                    + "list.")
    public List<SectorResponse> findAll() {
        return sectorService.findAll();
    }

    @GetMapping(params = "market")
    @Operation(summary = "List the sectors of one market, A to Z",
            description = "The stock sectors offered for the market. Without market the call returns those of both.")
    public List<SectorResponse> findByMarket(@RequestParam SectorMarket market) {
        return sectorService.findByMarket(market);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a sector by ID",
            description = "404 for an unknown ID.")
    public SectorResponse findById(@PathVariable Integer id) {
        return sectorService.findById(id);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a sector",
            description = "Changes the name only. 409 when another sector has it, 404 for an unknown ID.")
    public SectorResponse update(@PathVariable Integer id, @Valid @RequestBody SectorRequest request) {
        return sectorService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a sector",
            description = "409 while the sector still has stocks: delete or move them first. 404 for an unknown ID.")
    public ResponseEntity<Void> delete(@PathVariable Integer id) {
        sectorService.delete(id);
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    }
}
