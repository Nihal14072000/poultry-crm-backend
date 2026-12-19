package com.example.demo.controller;

import com.example.demo.dto.AccountingDtos.*;
import com.example.demo.service.AccountingService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/layer/accounting")
public class AccountingController {
    private final AccountingService service;

    public AccountingController(AccountingService service) {
        this.service = service;
    }

    @GetMapping("/overview")
    public AccountingOverview overview() {
        return service.getOverview();
    }

    @PostMapping("/ledgers")
    public LedgerView saveLedger(@RequestBody LedgerRequest req) {
        return service.saveLedger(req);
    }

    @GetMapping("/vouchers")
    public List<VoucherView> listVouchers(
            @RequestParam(required = false) String voucherType,
            @RequestParam(required = false) LocalDate fromDate,
            @RequestParam(required = false) LocalDate toDate
    ) {
        return service.listVouchers(voucherType, fromDate, toDate);
    }

    @PostMapping("/vouchers")
    @ResponseStatus(HttpStatus.CREATED)
    public VoucherView createVoucher(@RequestBody CreateVoucherRequest req) {
        return service.createManualVoucher(req);
    }

    @PostMapping("/vouchers/{id}/reverse")
    @ResponseStatus(HttpStatus.CREATED)
    public VoucherView reverseVoucher(@PathVariable Integer id, @RequestBody(required = false) ReversalRequest req) {
        return service.reverseVoucher(id, req);
    }

    @GetMapping("/cash-bank")
    public CashBankOverview cashBank(@RequestParam(required = false) Integer bankLedgerId) {
        return service.getCashBankOverview(bankLedgerId);
    }

    @PostMapping("/cash-bank/reconcile")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reconcile(@RequestBody ReconcileRequest req) {
        service.reconcileBankLine(req);
    }

    @GetMapping("/party-ledgers")
    public List<PartyLedgerSummaryRow> listPartyLedgers(@RequestParam(required = false) String partyType) {
        return service.listPartyLedgerSummaries(partyType);
    }

    @GetMapping("/party-ledgers/{ledgerId}")
    public PartyLedgerStatementView partyStatement(
            @PathVariable Integer ledgerId,
            @RequestParam(required = false) LocalDate fromDate,
            @RequestParam(required = false) LocalDate toDate
    ) {
        return service.getPartyLedgerStatement(ledgerId, fromDate, toDate);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleStatusException(ResponseStatusException ex) {
        String message = ex.getReason() != null ? ex.getReason() : ex.getMessage();
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message", message));
    }
}
