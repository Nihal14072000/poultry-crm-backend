package com.example.demo.tally.controller;

import com.example.demo.tally.dto.TallySyncDtos.*;
import com.example.demo.tally.service.TallySyncService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/tally/sync")
public class TallySyncController {
    private final TallySyncService service;

    public TallySyncController(TallySyncService service) {
        this.service = service;
    }

    @GetMapping("/status")
    public TallySyncStatusResponse status() {
        return service.getStatus();
    }

    @PutMapping("/config")
    public TallyConfigDto saveConfig(@RequestBody TallyConfigDto request) {
        return service.saveConfig(request);
    }

    @GetMapping(value = "/masters", produces = MediaType.APPLICATION_XML_VALUE)
    public ResponseEntity<byte[]> mastersXml() {
        String xml = service.generateMastersXml();
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(new MediaType("application", "xml", StandardCharsets.UTF_8));
        headers.setContentDisposition(ContentDisposition.attachment().filename("tally-masters.xml").build());
        return ResponseEntity.ok().headers(headers).body(xml.getBytes(StandardCharsets.UTF_8));
    }

    @GetMapping("/vouchers")
    public TallyVoucherBatchResponse nextVoucherBatch(@RequestParam(defaultValue = "250") int batchSize) {
        return service.getNextVoucherBatch(batchSize);
    }

    @GetMapping(value = "/vouchers/xml", produces = MediaType.APPLICATION_XML_VALUE)
    public ResponseEntity<byte[]> downloadVouchersXml(@RequestParam(defaultValue = "250") int batchSize) {
        TallyVoucherBatchResponse batch = service.getNextVoucherBatch(batchSize);
        String xml = batch.xml() == null || batch.xml().isBlank() ? "<ENVELOPE/>" : batch.xml();
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(new MediaType("application", "xml", StandardCharsets.UTF_8));
        headers.setContentDisposition(ContentDisposition.attachment().filename("tally-vouchers.xml").build());
        return ResponseEntity.ok().headers(headers).body(xml.getBytes(StandardCharsets.UTF_8));
    }

    @PostMapping("/ack")
    public TallyAckResultResponse acknowledge(@RequestBody TallyAckRequest request) {
        return service.acknowledgeBatch(request);
    }

    @PostMapping("/reset")
    public ResponseEntity<Void> reset() {
        service.resetSyncLog();
        return ResponseEntity.noContent().build();
    }

    @GetMapping(value = "/script", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<byte[]> downloadScript(HttpServletRequest request) {
        String baseUrl = request.getScheme() + "://" + request.getServerName()
                + ((request.getServerPort() == 80 || request.getServerPort() == 443) ? "" : ":" + request.getServerPort())
                + "/api";
        String script = service.buildSyncScript(baseUrl);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.TEXT_PLAIN);
        headers.setContentDisposition(ContentDisposition.attachment().filename("sync-tally.ps1").build());
        return ResponseEntity.ok().headers(headers).body(script.getBytes(StandardCharsets.UTF_8));
    }
}
