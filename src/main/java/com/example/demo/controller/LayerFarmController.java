package com.example.demo.controller;

import com.example.demo.dto.LayerFarmDtos.*;
import com.example.demo.entity.*;
import com.example.demo.service.LayerFarmService;
import com.example.demo.service.LayerInventoryService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/layer")
public class LayerFarmController {
    private final LayerFarmService service;
    private final LayerInventoryService inventoryService;

    public LayerFarmController(LayerFarmService service, LayerInventoryService inventoryService) {
        this.service = service;
        this.inventoryService = inventoryService;
    }

    @GetMapping("/summary")
    public DailySummaryView summary(@RequestParam(required = false) LocalDate date) {
        return service.getDailySummary(date);
    }

    // --- Masters ---

    @GetMapping("/sheds")
    public List<LayerShed> listSheds() {
        return service.listSheds();
    }

    @PostMapping("/sheds")
    public LayerShed saveShed(@RequestBody ShedRequest req) {
        return service.saveShed(req);
    }

    @DeleteMapping("/sheds/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteShed(@PathVariable Integer id) {
        service.deleteShed(id);
    }

    @GetMapping("/godowns")
    public List<LayerGodown> listGodowns() {
        return service.listGodowns();
    }

    @PostMapping("/godowns")
    public LayerGodown saveGodown(@RequestBody GodownRequest req) {
        return service.saveGodown(req);
    }

    @DeleteMapping("/godowns/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteGodown(@PathVariable Integer id) {
        service.deleteGodown(id);
    }

    @GetMapping("/items")
    public List<LayerItem> listItems(@RequestParam(required = false) String category) {
        return service.listItems(category);
    }

    @PostMapping("/items")
    public LayerItem saveItem(@RequestBody ItemRequest req) {
        return service.saveItem(req);
    }

    @DeleteMapping("/items/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteItem(@PathVariable Integer id) {
        service.deleteItem(id);
    }

    @GetMapping("/egg-grades")
    public List<LayerEggGrade> listEggGrades() {
        return service.listEggGrades();
    }

    @PostMapping("/egg-grades")
    public LayerEggGrade saveEggGrade(@RequestBody EggGradeRequest req) {
        return service.saveEggGrade(req);
    }

    @DeleteMapping("/egg-grades/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteEggGrade(@PathVariable Integer id) {
        service.deleteEggGrade(id);
    }

    // --- Bird Management ---

    @GetMapping("/batches")
    public List<LayerBirdBatch> listBatches() {
        return service.listBatches();
    }

    @PostMapping("/batches")
    @ResponseStatus(HttpStatus.CREATED)
    public LayerBirdBatch createBatch(@RequestBody CreateBatchRequest req) {
        return service.createBatch(req);
    }

    @GetMapping("/bird-allocations")
    public List<BirdAllocationView> listBirdAllocations() {
        return service.listBirdAllocations();
    }

    @GetMapping("/bird-movements")
    public List<BirdMovementView> listBirdMovements(@RequestParam(required = false) Integer batchId) {
        return service.listBirdMovements(batchId);
    }

    @PostMapping("/bird-movements")
    @ResponseStatus(HttpStatus.CREATED)
    public BirdMovementView recordBirdMovement(@RequestBody BirdMovementRequest req) {
        return service.recordBirdMovement(req);
    }

    // --- Daily Operations ---

    @GetMapping("/feed-consumptions")
    public List<ConsumptionView> listFeedConsumptions() {
        return service.listFeedConsumptions();
    }

    @PostMapping("/feed-consumptions")
    @ResponseStatus(HttpStatus.CREATED)
    public ConsumptionView recordFeedConsumption(@RequestBody ConsumptionRequest req) {
        return service.recordFeedConsumption(req);
    }

    @DeleteMapping("/feed-consumptions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteFeedConsumption(@PathVariable Integer id) {
        service.deleteFeedConsumption(id);
    }

    @GetMapping("/medicine-consumptions")
    public List<ConsumptionView> listMedicineConsumptions() {
        return service.listMedicineConsumptions();
    }

    @PostMapping("/medicine-consumptions")
    @ResponseStatus(HttpStatus.CREATED)
    public ConsumptionView recordMedicineConsumption(@RequestBody ConsumptionRequest req) {
        return service.recordMedicineConsumption(req);
    }

    @DeleteMapping("/medicine-consumptions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteMedicineConsumption(@PathVariable Integer id) {
        service.deleteMedicineConsumption(id);
    }

    @GetMapping("/egg-productions")
    public List<EggProductionView> listEggProductions() {
        return service.listEggProductions();
    }

    @PostMapping("/egg-productions")
    @ResponseStatus(HttpStatus.CREATED)
    public EggProductionView recordEggProduction(@RequestBody EggProductionRequest req) {
        return service.recordEggProduction(req);
    }

    @DeleteMapping("/egg-productions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteEggProduction(@PathVariable Integer id) {
        service.deleteEggProduction(id);
    }

    @GetMapping("/egg-stock")
    public List<EggStockView> listEggStock() {
        return service.listEggStock();
    }

    @GetMapping("/stock-movements")
    public List<StockMovementView> listStockMovements(
            @RequestParam(required = false) LocalDate fromDate,
            @RequestParam(required = false) LocalDate toDate,
            @RequestParam(required = false) String itemType
    ) {
        return inventoryService.listStockMovements(fromDate, toDate, itemType);
    }

    // --- Egg Grading & Transfers & Inventory ---

    @GetMapping("/egg-gradings")
    public List<EggGradingView> listEggGradings() {
        return inventoryService.listEggGradings();
    }

    @PostMapping("/egg-gradings")
    @ResponseStatus(HttpStatus.CREATED)
    public EggGradingView recordEggGrading(@RequestBody EggGradingRequest req) {
        return inventoryService.recordEggGrading(req);
    }

    @DeleteMapping("/egg-gradings/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteEggGrading(@PathVariable Integer id) {
        inventoryService.deleteEggGrading(id);
    }

    @GetMapping("/egg-transfers")
    public List<EggTransferView> listEggTransfers() {
        return inventoryService.listEggTransfers();
    }

    @PostMapping("/egg-transfers")
    @ResponseStatus(HttpStatus.CREATED)
    public EggTransferView recordEggTransfer(@RequestBody EggTransferRequest req) {
        return inventoryService.recordEggTransfer(req);
    }

    @DeleteMapping("/egg-transfers/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteEggTransfer(@PathVariable Integer id) {
        inventoryService.deleteEggTransfer(id);
    }

    @PostMapping("/stock-adjustments")
    @ResponseStatus(HttpStatus.CREATED)
    public void recordStockAdjustment(@RequestBody StockAdjustmentRequest req) {
        inventoryService.recordStockAdjustment(req);
    }

    @GetMapping("/egg-stock-register")
    public List<EggStockRegisterRow> eggStockRegister(
            @RequestParam(required = false) LocalDate fromDate,
            @RequestParam(required = false) LocalDate toDate,
            @RequestParam(required = false) Integer godownId,
            @RequestParam(required = false) Integer gradeId
    ) {
        return inventoryService.getEggStockRegister(fromDate, toDate, godownId, gradeId);
    }

    @GetMapping("/inventory/overview")
    public InventoryOverviewView inventoryOverview() {
        return inventoryService.getInventoryOverview();
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleStatusException(ResponseStatusException ex) {
        String message = ex.getReason() != null ? ex.getReason() : ex.getMessage();
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message", message));
    }
}
