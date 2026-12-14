package com.example.demo.controller;

import com.example.demo.dto.DeliveryInvoiceDto;
import com.example.demo.service.DeliveryInvoiceService;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class DeliveryInvoiceController {
    private final DeliveryInvoiceService invoiceService;

    public DeliveryInvoiceController(DeliveryInvoiceService invoiceService) {
        this.invoiceService = invoiceService;
    }

    @GetMapping("/trips/{tripId}/invoices")
    public List<DeliveryInvoiceDto> listByTrip(@PathVariable Integer tripId) {
        return invoiceService.listByTrip(tripId);
    }

    @PostMapping("/trips/{tripId}/vendor-deliveries/{vendorDeliveryId}/invoice")
    public DeliveryInvoiceDto generateOrRegenerate(
            @PathVariable Integer tripId,
            @PathVariable Integer vendorDeliveryId
    ) {
        return invoiceService.generateOrRegenerate(tripId, vendorDeliveryId);
    }

    @GetMapping("/invoices/{invoiceId}/pdf")
    public ResponseEntity<byte[]> downloadPdf(
            @PathVariable Integer invoiceId,
            @RequestParam(defaultValue = "false") boolean download
    ) {
        DeliveryInvoiceService.LoadedPdf loaded = invoiceService.loadPdf(invoiceId);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(
                (download ? ContentDisposition.attachment() : ContentDisposition.inline())
                        .filename(loaded.filename())
                        .build()
        );
        return ResponseEntity.ok().headers(headers).body(loaded.bytes());
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleStatusException(ResponseStatusException ex) {
        String message = ex.getReason() != null ? ex.getReason() : ex.getMessage();
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message", message));
    }
}
