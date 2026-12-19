package com.example.demo.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class LayerFarmDtos {
    private LayerFarmDtos() {}

    public record ShedRequest(Integer id, String code, String name, Integer capacity, String location, Boolean isActive) {}

    public record GodownRequest(Integer id, String code, String name, String location, Boolean isActive) {}

    public record ItemRequest(
            Integer id,
            String sku,
            String name,
            String category,
            String unit,
            BigDecimal openingStock,
            BigDecimal minStockAlert,
            Boolean isActive
    ) {}

    public record EggGradeRequest(Integer id, String name, Integer sortOrder, Boolean isDamage, Boolean isActive) {}

    public record CreateBatchRequest(
            String batchCode,
            String breed,
            Integer shedId,
            LocalDate placementDate,
            Integer initialQty,
            String notes
    ) {}

    public record BirdMovementRequest(
            Integer batchId,
            String movementType,
            Integer fromShedId,
            Integer toShedId,
            Integer qty,
            LocalDate movementDate,
            String notes
    ) {}

    public record ConsumptionRequest(
            LocalDate logDate,
            Integer shedId,
            Integer batchId,
            Integer itemId,
            BigDecimal qty,
            String notes
    ) {}

    public record EggProductionRequest(
            LocalDate productionDate,
            Integer shedId,
            Integer batchId,
            Integer godownId,
            Integer totalEggs,
            String notes
    ) {}

    public record BirdAllocationView(
            Integer id,
            Integer batchId,
            String batchCode,
            String breed,
            Integer shedId,
            String shedCode,
            String shedName,
            Integer liveQty
    ) {}

    public record BirdMovementView(
            Integer id,
            Integer batchId,
            String batchCode,
            String movementType,
            Integer fromShedId,
            String fromShedName,
            Integer toShedId,
            String toShedName,
            Integer qty,
            LocalDate movementDate,
            String notes
    ) {}

    public record ConsumptionView(
            Integer id,
            LocalDate logDate,
            Integer shedId,
            String shedName,
            Integer batchId,
            String batchCode,
            Integer itemId,
            String itemName,
            String unit,
            BigDecimal qty,
            String notes
    ) {}

    public record EggProductionView(
            Integer id,
            LocalDate productionDate,
            Integer shedId,
            String shedName,
            Integer batchId,
            String batchCode,
            Integer godownId,
            String godownName,
            Integer totalEggs,
            String notes
    ) {}

    public record EggStockView(
            Integer id,
            Integer godownId,
            String godownName,
            Integer eggGradeId,
            String eggGradeName,
            boolean isDamage,
            Integer qty
    ) {}

    public record EggGradingLineInput(Integer eggGradeId, Integer qty) {}

    public record EggGradingRequest(
            LocalDate gradingDate,
            Integer godownId,
            Integer sourceGradeId,
            List<EggGradingLineInput> lines,
            String notes
    ) {}

    public record EggGradingLineView(Integer id, Integer eggGradeId, String eggGradeName, boolean isDamage, Integer qty) {}

    public record EggGradingView(
            Integer id,
            LocalDate gradingDate,
            Integer godownId,
            String godownName,
            Integer sourceGradeId,
            String sourceGradeName,
            Integer totalGradedQty,
            String notes,
            List<EggGradingLineView> lines
    ) {}

    public record EggTransferRequest(
            LocalDate transferDate,
            Integer fromGodownId,
            Integer toGodownId,
            Integer eggGradeId,
            Integer qty,
            String notes
    ) {}

    public record EggTransferView(
            Integer id,
            LocalDate transferDate,
            Integer fromGodownId,
            String fromGodownName,
            Integer toGodownId,
            String toGodownName,
            Integer eggGradeId,
            String eggGradeName,
            Integer qty,
            String notes
    ) {}

    public record StockAdjustmentRequest(
            LocalDate movementDate,
            String itemType,
            Integer itemId,
            Integer godownId,
            Integer eggGradeId,
            String movementType,
            BigDecimal qty,
            String notes
    ) {}

    public record EggStockRegisterRow(
            Integer godownId,
            String godownName,
            Integer eggGradeId,
            String eggGradeName,
            boolean isDamage,
            int openingStock,
            int production,
            int stockIn,
            int sales,
            int damage,
            int stockOut,
            int closingStock
    ) {}

    public record ItemInventoryRow(
            Integer itemId,
            String sku,
            String name,
            String category,
            String unit,
            BigDecimal openingStock,
            BigDecimal purchaseIn,
            BigDecimal consumed,
            BigDecimal adjustmentNet,
            BigDecimal closingStock,
            BigDecimal minStockAlert,
            boolean lowStock
    ) {}

    public record StockMovementView(
            Integer id,
            LocalDate movementDate,
            String itemType,
            String itemLabel,
            String locationLabel,
            String movementType,
            BigDecimal qtyIn,
            BigDecimal qtyOut,
            String sourceType,
            String notes
    ) {}

    public record InventoryOverviewView(
            int totalEggs,
            int saleableEggs,
            int crackedOrDamagedEggs,
            List<EggStockView> eggStock,
            List<ItemInventoryRow> itemInventory,
            List<ItemInventoryRow> lowStockItems,
            List<BirdAllocationView> birdAllocations
    ) {}

    public record DailySummaryView(
            LocalDate date,
            int totalLiveBirds,
            int mortalityOnDate,
            int inwardOnDate,
            int eggsProducedOnDate,
            int totalEggsInStock,
            BigDecimal feedConsumedOnDate,
            BigDecimal medicineConsumedOnDate,
            int lowStockItemsCount
    ) {}
}
