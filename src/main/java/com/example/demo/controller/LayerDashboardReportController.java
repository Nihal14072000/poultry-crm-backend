package com.example.demo.controller;

import com.example.demo.dto.LayerCommerceDtos.ExecutiveDashboardView;
import com.example.demo.dto.LayerCommerceDtos.ReportTable;
import com.example.demo.service.LayerDashboardReportService;
import com.example.demo.service.LayerReportExportService;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/api/layer")
public class LayerDashboardReportController {
    private static final MediaType XLSX_MEDIA_TYPE =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final LayerDashboardReportService reportService;
    private final LayerReportExportService exportService;

    public LayerDashboardReportController(
            LayerDashboardReportService reportService,
            LayerReportExportService exportService
    ) {
        this.reportService = reportService;
        this.exportService = exportService;
    }

    @GetMapping("/dashboard")
    public ExecutiveDashboardView dashboard(
            @RequestParam(required = false) LocalDate fromDate,
            @RequestParam(required = false) LocalDate toDate
    ) {
        return reportService.getExecutiveDashboard(fromDate, toDate);
    }

    @GetMapping("/reports/{reportKey}")
    public ReportTable report(
            @PathVariable String reportKey,
            @RequestParam(required = false) LocalDate fromDate,
            @RequestParam(required = false) LocalDate toDate,
            @RequestParam(required = false) Integer ledgerId,
            @RequestParam(required = false) Integer godownId,
            @RequestParam(required = false) Integer gradeId
    ) {
        return reportService.generateReport(reportKey, fromDate, toDate, ledgerId, godownId, gradeId);
    }

    @GetMapping("/reports/{reportKey}/export")
    public ResponseEntity<byte[]> export(
            @PathVariable String reportKey,
            @RequestParam(defaultValue = "pdf") String format,
            @RequestParam(required = false) LocalDate fromDate,
            @RequestParam(required = false) LocalDate toDate,
            @RequestParam(required = false) Integer ledgerId,
            @RequestParam(required = false) Integer godownId,
            @RequestParam(required = false) Integer gradeId
    ) {
        ReportTable table = reportService.generateReport(reportKey, fromDate, toDate, ledgerId, godownId, gradeId);
        boolean isExcel = "xlsx".equalsIgnoreCase(format) || "excel".equalsIgnoreCase(format);
        byte[] bytes = isExcel ? exportService.toExcelXlsx(table) : exportService.toPdf(table);
        String ext = isExcel ? "xlsx" : "pdf";
        String filename = reportKey.replaceAll("[^a-zA-Z0-9._-]+", "_").toLowerCase(Locale.ROOT) + "." + ext;

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(isExcel ? XLSX_MEDIA_TYPE : MediaType.APPLICATION_PDF);
        headers.setContentDisposition(ContentDisposition.attachment().filename(filename).build());
        return ResponseEntity.ok().headers(headers).body(bytes);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleStatusException(ResponseStatusException ex) {
        String message = ex.getReason() != null ? ex.getReason() : ex.getMessage();
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message", message));
    }
}
