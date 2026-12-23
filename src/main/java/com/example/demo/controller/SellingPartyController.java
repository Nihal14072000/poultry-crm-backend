package com.example.demo.controller;

import com.example.demo.dto.PagedResponse;
import com.example.demo.dto.PartyMergeDtos.PartyMergeExecuteResponse;
import com.example.demo.dto.PartyMergeDtos.PartyMergePreviewResponse;
import com.example.demo.dto.PartyMergeDtos.PartyMergeRequest;
import com.example.demo.entity.SellingParty;
import com.example.demo.service.PartyLedgerReportService;
import com.example.demo.service.PartyMergeService;
import com.example.demo.service.SellingPartyService;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/selling-parties")
public class SellingPartyController {
    private final SellingPartyService service;
    private final PartyMergeService partyMergeService;
    private final PartyLedgerReportService partyLedgerReportService;

    public SellingPartyController(
            SellingPartyService service,
            PartyMergeService partyMergeService,
            PartyLedgerReportService partyLedgerReportService
    ) {
        this.service = service;
        this.partyMergeService = partyMergeService;
        this.partyLedgerReportService = partyLedgerReportService;
    }

    @GetMapping
    public List<SellingParty> findAll() {
        return service.findAll();
    }

    @GetMapping("/paged")
    public PagedResponse<SellingParty> findPaged(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String search
    ) {
        return PagedResponse.from(service.findPage(page, size, search));
    }

    @GetMapping("/{id}")
    public ResponseEntity<SellingParty> findById(@PathVariable Integer id) {
        return service.findById(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping
    public ResponseEntity<SellingParty> create(@RequestBody SellingParty sellingParty) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(sellingParty));
    }

    @PutMapping("/{id}")
    public ResponseEntity<SellingParty> update(
            @PathVariable Integer id,
            @RequestBody SellingParty sellingParty
    ) {
        return service.update(id, sellingParty)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Integer id) {
        if (!service.delete(id)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/merge/preview")
    public PartyMergePreviewResponse previewMerge(@RequestBody PartyMergeRequest request) {
        return partyMergeService.previewSellingMerge(request);
    }

    @PostMapping("/merge")
    public PartyMergeExecuteResponse merge(@RequestBody PartyMergeRequest request) {
        return partyMergeService.mergeSellingParties(request);
    }

    @GetMapping("/{id}/ledger/pdf")
    public ResponseEntity<byte[]> ledgerPdf(
            @PathVariable Integer id,
            @RequestParam LocalDate fromDate,
            @RequestParam LocalDate toDate
    ) {
        byte[] pdf = partyLedgerReportService.generateSellingPartyLedgerPdf(id, fromDate, toDate);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(ContentDisposition.inline()
                .filename("customer-ledger-" + id + ".pdf")
                .build());
        return new ResponseEntity<>(pdf, headers, HttpStatus.OK);
    }
}
