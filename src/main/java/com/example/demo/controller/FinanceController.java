package com.example.demo.controller;

import com.example.demo.dto.FinanceSummaryResponse;
import com.example.demo.dto.FinanceSettlementWriteRequest;
import com.example.demo.dto.FinanceAllocationWriteRequest;
import com.example.demo.dto.PagedResponse;
import com.example.demo.entity.FinanceOrderSettlement;
import com.example.demo.entity.FinancePaymentAllocation;
import com.example.demo.service.FinanceService;
import com.example.demo.service.GroupSummaryService;
import com.example.demo.service.GroupSummaryService.GroupSummaryPageResponse;
import com.example.demo.service.TradeRegisterService;
import com.example.demo.service.TradeRegisterService.TradeRegisterPageResponse;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/finance")
public class FinanceController {
    private final FinanceService service;
    private final TradeRegisterService tradeRegisterService;
    private final GroupSummaryService groupSummaryService;

    public FinanceController(FinanceService service, TradeRegisterService tradeRegisterService) {
        this(service, tradeRegisterService, null);
    }

    @Autowired
    public FinanceController(
            FinanceService service,
            TradeRegisterService tradeRegisterService,
            GroupSummaryService groupSummaryService
    ) {
        this.service = service;
        this.tradeRegisterService = tradeRegisterService;
        this.groupSummaryService = groupSummaryService;
    }

    @GetMapping("/settlements")
    public List<FinanceOrderSettlement> settlements() { return service.settlements(); }

    @GetMapping("/trips/{tripId}/settlements")
    public List<FinanceOrderSettlement> tripSettlements(@PathVariable Integer tripId) { return service.tripSettlements(tripId); }

    @PostMapping("/settlements")
    public ResponseEntity<FinanceOrderSettlement> createSettlement(@RequestBody FinanceSettlementWriteRequest request) {
        FinanceOrderSettlement settlement = new FinanceOrderSettlement();
        settlement.setTripId(request.getTripId());
        settlement.setOrderId(request.getOrderId());
        settlement.setBuyingPartyId(request.getBuyingPartyId());
        settlement.setSellingPartyId(request.getSellingPartyId());
        settlement.setSettlementDate(request.getSettlementDate());
        settlement.setDueDate(request.getDueDate());
        settlement.setCurrencyCode(request.getCurrencyCode());
        settlement.setOrderAmount(request.getOrderAmount());
        settlement.setBrokerageAmount(request.getBrokerageAmount());
        settlement.setBrokeragePayer(request.getBrokeragePayer());
        settlement.setNotes(request.getNotes());
        return ResponseEntity.status(HttpStatus.CREATED).body(service.createSettlement(settlement));
    }

    @PostMapping("/allocations")
    public ResponseEntity<FinancePaymentAllocation> allocate(@RequestBody FinanceAllocationWriteRequest request) {
        FinancePaymentAllocation allocation = new FinancePaymentAllocation();
        allocation.setPaymentId(request.getPaymentId());
        allocation.setSettlementId(request.getSettlementId());
        allocation.setAllocatedAmount(request.getAllocatedAmount());
        allocation.setAllocationDate(request.getAllocationDate());
        allocation.setNote(request.getNote());
        return ResponseEntity.status(HttpStatus.CREATED).body(service.allocate(allocation));
    }

    @GetMapping("/receivables")
    public List<Map<String, Object>> receivables(@RequestParam(required = false) Integer tripId,
                                                 @RequestParam(required = false) Integer buyingPartyId) {
        return service.buyers(tripId, buyingPartyId);
    }

    @GetMapping("/payables")
    public List<Map<String, Object>> payables(@RequestParam(required = false) Integer tripId,
                                              @RequestParam(required = false) Integer sellingPartyId) {
        return service.sellers(tripId, sellingPartyId);
    }

    @GetMapping("/trips/summary")
    public List<Map<String, Object>> tripSummary(@RequestParam(required = false) Integer tripId) {
        return service.tripSummaries(tripId);
    }

    @GetMapping("/summary")
    public FinanceSummaryResponse summary(
            @RequestParam(required = false) Integer buyingPartyId,
            @RequestParam(required = false) Integer sellingPartyId) {
        return service.summary(buyingPartyId, sellingPartyId);
    }

    @GetMapping("/sales-register")
    public TradeRegisterPageResponse salesRegister(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) LocalDate fromDate,
            @RequestParam(required = false) LocalDate toDate) {
        return tradeRegisterService.salesRegister(page, size, fromDate, toDate);
    }

    @GetMapping("/purchase-register")
    public TradeRegisterPageResponse purchaseRegister(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) LocalDate fromDate,
            @RequestParam(required = false) LocalDate toDate) {
        return tradeRegisterService.purchaseRegister(page, size, fromDate, toDate);
    }

    @GetMapping(value = "/sales-register/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public void salesRegisterPdf(
            @RequestParam LocalDate fromDate,
            @RequestParam LocalDate toDate,
            HttpServletResponse response) throws IOException {
        preparePdfResponse(response, "sales-register-" + fromDate + "-to-" + toDate + ".pdf");
        tradeRegisterService.streamSalesRegisterPdf(fromDate, toDate, response.getOutputStream());
    }

    @GetMapping(value = "/purchase-register/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public void purchaseRegisterPdf(
            @RequestParam LocalDate fromDate,
            @RequestParam LocalDate toDate,
            HttpServletResponse response) throws IOException {
        preparePdfResponse(response, "purchase-register-" + fromDate + "-to-" + toDate + ".pdf");
        tradeRegisterService.streamPurchaseRegisterPdf(fromDate, toDate, response.getOutputStream());
    }

    @GetMapping(value = "/sales-register/excel", produces = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    public void salesRegisterExcel(
            @RequestParam LocalDate fromDate,
            @RequestParam LocalDate toDate,
            HttpServletResponse response) throws IOException {
        prepareExcelResponse(response, "sales-register-" + fromDate + "-to-" + toDate + ".xlsx");
        tradeRegisterService.streamSalesRegisterExcel(fromDate, toDate, response.getOutputStream());
    }

    @GetMapping(value = "/purchase-register/excel", produces = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    public void purchaseRegisterExcel(
            @RequestParam LocalDate fromDate,
            @RequestParam LocalDate toDate,
            HttpServletResponse response) throws IOException {
        prepareExcelResponse(response, "purchase-register-" + fromDate + "-to-" + toDate + ".xlsx");
        tradeRegisterService.streamPurchaseRegisterExcel(fromDate, toDate, response.getOutputStream());
    }

    @GetMapping(value = "/sales-register/multi-item-excel", produces = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    public void salesRegisterMultiItemExcel(
            @RequestParam LocalDate fromDate,
            @RequestParam LocalDate toDate,
            HttpServletResponse response) throws IOException {
        prepareExcelResponse(response, "multi-item-sales-" + fromDate + "-to-" + toDate + ".xlsx");
        tradeRegisterService.streamMultiItemSalesExcel(fromDate, toDate, response.getOutputStream());
    }

    @GetMapping(value = "/purchase-register/multi-item-excel", produces = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    public void purchaseRegisterMultiItemExcel(
            @RequestParam LocalDate fromDate,
            @RequestParam LocalDate toDate,
            HttpServletResponse response) throws IOException {
        prepareExcelResponse(response, "multi-item-purchase-" + fromDate + "-to-" + toDate + ".xlsx");
        tradeRegisterService.streamMultiItemPurchaseExcel(fromDate, toDate, response.getOutputStream());
    }

    @GetMapping("/group-summary")
    public GroupSummaryPageResponse groupSummary(
            @RequestParam(defaultValue = "DEBTORS") String group,
            @RequestParam LocalDate fromDate,
            @RequestParam LocalDate toDate,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        return groupSummaryService.getGroupSummary(group, fromDate, toDate, search, page, size);
    }

    @GetMapping(value = "/group-summary/excel", produces = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    public void groupSummaryExcel(
            @RequestParam(defaultValue = "DEBTORS") String group,
            @RequestParam LocalDate fromDate,
            @RequestParam LocalDate toDate,
            @RequestParam(required = false) String search,
            HttpServletResponse response) throws IOException {
        String slug = "CREDITORS".equalsIgnoreCase(group) ? "creditors" : "debtors";
        prepareExcelResponse(response, "group-summary-" + slug + "-" + fromDate + "-to-" + toDate + ".xlsx");
        groupSummaryService.streamGroupSummaryExcel(group, fromDate, toDate, search, response.getOutputStream());
    }

    private static void prepareExcelResponse(HttpServletResponse response, String filename) {
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader(
                HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.attachment().filename(filename).build().toString()
        );
    }

    private static void preparePdfResponse(HttpServletResponse response, String filename) {
        response.setContentType(MediaType.APPLICATION_PDF_VALUE);
        response.setHeader(
                HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.inline().filename(filename).build().toString()
        );
    }
}
