package com.example.demo.controller;

import com.example.demo.dto.LayerCommerceDtos.*;
import com.example.demo.service.LayerCommerceService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/layer")
public class LayerCommerceController {
    private final LayerCommerceService service;

    public LayerCommerceController(LayerCommerceService service) {
        this.service = service;
    }

    @GetMapping("/purchases")
    public List<PurchaseView> listPurchases() {
        return service.listPurchases();
    }

    @PostMapping("/purchases")
    @ResponseStatus(HttpStatus.CREATED)
    public PurchaseView createPurchase(@RequestBody CreatePurchaseRequest req) {
        return service.createPurchase(req);
    }

    @PostMapping("/purchases/{id}/cancel")
    public PurchaseView cancelPurchase(@PathVariable Integer id) {
        return service.cancelPurchase(id);
    }

    @GetMapping("/sales")
    public List<SaleView> listSales() {
        return service.listSales();
    }

    @PostMapping("/sales")
    @ResponseStatus(HttpStatus.CREATED)
    public SaleView createSale(@RequestBody CreateSaleRequest req) {
        return service.createSale(req);
    }

    @PostMapping("/sales/{id}/cancel")
    public SaleView cancelSale(@PathVariable Integer id) {
        return service.cancelSale(id);
    }

    @GetMapping("/expenses")
    public List<ExpenseView> listExpenses() {
        return service.listExpenses();
    }

    @PostMapping("/expenses")
    @ResponseStatus(HttpStatus.CREATED)
    public ExpenseView createExpense(@RequestBody CreateExpenseRequest req) {
        return service.createExpense(req);
    }

    @PostMapping("/expenses/{id}/cancel")
    public ExpenseView cancelExpense(@PathVariable Integer id) {
        return service.cancelExpense(id);
    }

    @GetMapping("/audit-logs")
    public List<AuditLogView> listAuditLogs() {
        return service.listAuditLogs();
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleStatusException(ResponseStatusException ex) {
        String message = ex.getReason() != null ? ex.getReason() : ex.getMessage();
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message", message));
    }
}
