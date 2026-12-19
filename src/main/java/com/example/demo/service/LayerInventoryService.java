package com.example.demo.service;

import com.example.demo.dto.LayerFarmDtos.*;
import com.example.demo.entity.*;
import com.example.demo.repository.*;
import com.example.demo.security.TenantContext;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class LayerInventoryService {
    private final LayerFarmService farmService;
    private final LayerEggGradingRepository gradingRepo;
    private final LayerEggGradingLineRepository gradingLineRepo;
    private final LayerStockTransferRepository transferRepo;
    private final LayerGodownRepository godownRepo;
    private final LayerEggGradeRepository gradeRepo;
    private final LayerItemRepository itemRepo;
    private final LayerStockMovementRepository stockMoveRepo;

    public LayerInventoryService(
            LayerFarmService farmService,
            LayerEggGradingRepository gradingRepo,
            LayerEggGradingLineRepository gradingLineRepo,
            LayerStockTransferRepository transferRepo,
            LayerGodownRepository godownRepo,
            LayerEggGradeRepository gradeRepo,
            LayerItemRepository itemRepo,
            LayerStockMovementRepository stockMoveRepo
    ) {
        this.farmService = farmService;
        this.gradingRepo = gradingRepo;
        this.gradingLineRepo = gradingLineRepo;
        this.transferRepo = transferRepo;
        this.godownRepo = godownRepo;
        this.gradeRepo = gradeRepo;
        this.itemRepo = itemRepo;
        this.stockMoveRepo = stockMoveRepo;
    }

    // --- Egg Grading ---

    @Transactional(readOnly = true)
    public List<EggGradingView> listEggGradings() {
        long tenantId = TenantContext.requireTenantId();
        List<LayerEggGrading> gradings = gradingRepo.findByTenantIdAndIsDeletedFalseOrderByGradingDateDescIdDesc(tenantId);
        if (gradings.isEmpty()) return List.of();
        Map<Integer, LayerGodown> godowns = farmService.mapGodowns(tenantId);
        Map<Integer, LayerEggGrade> grades = mapGrades(tenantId);
        List<Integer> ids = gradings.stream().map(LayerEggGrading::getId).toList();
        Map<Integer, List<LayerEggGradingLine>> linesByGrading = new HashMap<>();
        gradingLineRepo.findByTenantIdAndGradingIdInOrderByIdAsc(tenantId, ids).forEach(line ->
                linesByGrading.computeIfAbsent(line.getGradingId(), k -> new ArrayList<>()).add(line));

        return gradings.stream().map(g -> {
            LayerGodown godown = godowns.get(g.getGodownId());
            LayerEggGrade srcGrade = grades.get(g.getSourceGradeId());
            List<EggGradingLineView> lineViews = linesByGrading.getOrDefault(g.getId(), List.of()).stream()
                    .map(l -> {
                        LayerEggGrade target = grades.get(l.getEggGradeId());
                        return new EggGradingLineView(
                                l.getId(),
                                l.getEggGradeId(),
                                target != null ? target.getName() : "Grade #" + l.getEggGradeId(),
                                target != null && Boolean.TRUE.equals(target.getIsDamage()),
                                l.getQty()
                        );
                    })
                    .toList();
            return new EggGradingView(
                    g.getId(),
                    g.getGradingDate(),
                    g.getGodownId(),
                    godown != null ? godown.getName() : "Godown #" + g.getGodownId(),
                    g.getSourceGradeId(),
                    srcGrade != null ? srcGrade.getName() : "Grade #" + g.getSourceGradeId(),
                    g.getTotalGradedQty(),
                    g.getNotes(),
                    lineViews
            );
        }).toList();
    }

    @Transactional
    public EggGradingView recordEggGrading(EggGradingRequest req) {
        long tenantId = TenantContext.requireTenantId();
        if (req.godownId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Godown is required.");
        }
        LayerGodown godown = godownRepo.findByIdAndTenantIdAndIsDeletedFalse(req.godownId(), tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Godown not found"));
        LayerEggGrade sourceGrade = req.sourceGradeId() != null
                ? gradeRepo.findByIdAndTenantIdAndIsDeletedFalse(req.sourceGradeId(), tenantId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Source grade not found"))
                : farmService.ensureUngradedGrade(tenantId);

        List<EggGradingLineInput> validLines = req.lines() == null ? List.of()
                : req.lines().stream().filter(l -> l.eggGradeId() != null && l.qty() != null && l.qty() > 0).toList();
        if (validLines.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter at least one target grade with positive quantity.");
        }

        Map<Integer, LayerEggGrade> grades = mapGrades(tenantId);
        int totalGraded = 0;
        for (EggGradingLineInput line : validLines) {
            if (Objects.equals(line.eggGradeId(), sourceGrade.getId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Target grade cannot be the same as source grade.");
            }
            if (!grades.containsKey(line.eggGradeId())) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Target egg grade not found: " + line.eggGradeId());
            }
            totalGraded += line.qty();
        }

        // Deduct from source grade first (enforces non-negative stock; preserves total eggs invariant)
        farmService.adjustEggStock(tenantId, godown.getId(), sourceGrade.getId(), -totalGraded);

        LocalDate gradingDate = req.gradingDate() != null ? req.gradingDate() : LocalDate.now();
        LayerEggGrading header = new LayerEggGrading();
        header.setTenantId(tenantId);
        header.setGradingDate(gradingDate);
        header.setGodownId(godown.getId());
        header.setSourceGradeId(sourceGrade.getId());
        header.setTotalGradedQty(totalGraded);
        header.setNotes(farmService.trimOrNull(req.notes()));
        header.setIsDeleted(false);
        header.setCreatedAt(LocalDateTime.now());
        LayerEggGrading saved = gradingRepo.save(header);

        farmService.recordStockMovement(
                tenantId, gradingDate, "EGG", null, sourceGrade.getId(), godown.getId(), null, null,
                "GRADE_OUT", BigDecimal.ZERO, BigDecimal.valueOf(totalGraded),
                "EGG_GRADING", saved.getId(), "Graded from " + sourceGrade.getName());

        List<EggGradingLineView> savedViews = new ArrayList<>();
        for (EggGradingLineInput input : validLines) {
            LayerEggGradingLine line = new LayerEggGradingLine();
            line.setTenantId(tenantId);
            line.setGradingId(saved.getId());
            line.setEggGradeId(input.eggGradeId());
            line.setQty(input.qty());
            LayerEggGradingLine savedLine = gradingLineRepo.save(line);

            farmService.adjustEggStock(tenantId, godown.getId(), input.eggGradeId(), input.qty());
            LayerEggGrade target = grades.get(input.eggGradeId());
            farmService.recordStockMovement(
                    tenantId, gradingDate, "EGG", null, input.eggGradeId(), godown.getId(), null, null,
                    "GRADE_IN", BigDecimal.valueOf(input.qty()), BigDecimal.ZERO,
                    "EGG_GRADING", saved.getId(), "Graded into " + target.getName());
            savedViews.add(new EggGradingLineView(
                    savedLine.getId(), target.getId(), target.getName(), Boolean.TRUE.equals(target.getIsDamage()), savedLine.getQty()));
        }

        return new EggGradingView(
                saved.getId(), gradingDate, godown.getId(), godown.getName(),
                sourceGrade.getId(), sourceGrade.getName(), totalGraded, saved.getNotes(), savedViews);
    }

    @Transactional
    public void deleteEggGrading(Integer id) {
        long tenantId = TenantContext.requireTenantId();
        LayerEggGrading header = gradingRepo.findByIdAndTenantIdAndIsDeletedFalse(id, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Egg grading entry not found"));
        List<LayerEggGradingLine> lines = gradingLineRepo.findByTenantIdAndGradingIdOrderByIdAsc(tenantId, header.getId());
        for (LayerEggGradingLine line : lines) {
            farmService.adjustEggStock(tenantId, header.getGodownId(), line.getEggGradeId(), -line.getQty());
            farmService.recordStockMovement(
                    tenantId, header.getGradingDate(), "EGG", null, line.getEggGradeId(), header.getGodownId(), null, null,
                    "ADJUSTMENT", BigDecimal.ZERO, BigDecimal.valueOf(line.getQty()),
                    "EGG_GRADING_REVERSAL", header.getId(), "Reversed grading entry");
        }
        farmService.adjustEggStock(tenantId, header.getGodownId(), header.getSourceGradeId(), header.getTotalGradedQty());
        farmService.recordStockMovement(
                tenantId, header.getGradingDate(), "EGG", null, header.getSourceGradeId(), header.getGodownId(), null, null,
                "ADJUSTMENT", BigDecimal.valueOf(header.getTotalGradedQty()), BigDecimal.ZERO,
                "EGG_GRADING_REVERSAL", header.getId(), "Reversed grading entry");
        header.setIsDeleted(true);
        gradingRepo.save(header);
    }

    // --- Stock Transfers Between Godowns ---

    @Transactional(readOnly = true)
    public List<EggTransferView> listEggTransfers() {
        long tenantId = TenantContext.requireTenantId();
        Map<Integer, LayerGodown> godowns = farmService.mapGodowns(tenantId);
        Map<Integer, LayerEggGrade> grades = mapGrades(tenantId);
        return transferRepo.findByTenantIdAndIsDeletedFalseOrderByTransferDateDescIdDesc(tenantId).stream()
                .filter(t -> "EGG".equalsIgnoreCase(t.getItemType()))
                .map(t -> {
                    LayerGodown from = godowns.get(t.getFromGodownId());
                    LayerGodown to = godowns.get(t.getToGodownId());
                    LayerEggGrade grade = t.getEggGradeId() != null ? grades.get(t.getEggGradeId()) : null;
                    return new EggTransferView(
                            t.getId(),
                            t.getTransferDate(),
                            t.getFromGodownId(),
                            from != null ? from.getName() : "Godown #" + t.getFromGodownId(),
                            t.getToGodownId(),
                            to != null ? to.getName() : "Godown #" + t.getToGodownId(),
                            t.getEggGradeId(),
                            grade != null ? grade.getName() : "Grade #" + t.getEggGradeId(),
                            t.getQty().intValue(),
                            t.getNotes()
                    );
                })
                .toList();
    }

    @Transactional
    public EggTransferView recordEggTransfer(EggTransferRequest req) {
        long tenantId = TenantContext.requireTenantId();
        if (req.fromGodownId() == null || req.toGodownId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Source and destination godowns are required.");
        }
        if (Objects.equals(req.fromGodownId(), req.toGodownId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Source and destination godowns must be different.");
        }
        if (req.eggGradeId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Egg grade is required.");
        }
        int qty = req.qty() == null ? 0 : req.qty();
        if (qty <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Transfer quantity must be greater than 0.");
        }
        LayerGodown from = godownRepo.findByIdAndTenantIdAndIsDeletedFalse(req.fromGodownId(), tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Source godown not found"));
        LayerGodown to = godownRepo.findByIdAndTenantIdAndIsDeletedFalse(req.toGodownId(), tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Destination godown not found"));
        LayerEggGrade grade = gradeRepo.findByIdAndTenantIdAndIsDeletedFalse(req.eggGradeId(), tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Egg grade not found"));

        farmService.adjustEggStock(tenantId, from.getId(), grade.getId(), -qty);
        farmService.adjustEggStock(tenantId, to.getId(), grade.getId(), qty);

        LocalDate transferDate = req.transferDate() != null ? req.transferDate() : LocalDate.now();
        LayerStockTransfer entity = new LayerStockTransfer();
        entity.setTenantId(tenantId);
        entity.setTransferDate(transferDate);
        entity.setItemType("EGG");
        entity.setFromGodownId(from.getId());
        entity.setToGodownId(to.getId());
        entity.setEggGradeId(grade.getId());
        entity.setQty(BigDecimal.valueOf(qty));
        entity.setNotes(farmService.trimOrNull(req.notes()));
        entity.setIsDeleted(false);
        entity.setCreatedAt(LocalDateTime.now());
        LayerStockTransfer saved = transferRepo.save(entity);

        farmService.recordStockMovement(
                tenantId, transferDate, "EGG", null, grade.getId(), from.getId(), null, null,
                "TRANSFER_OUT", BigDecimal.ZERO, BigDecimal.valueOf(qty),
                "GODOWN_TRANSFER", saved.getId(), "To " + to.getName());
        farmService.recordStockMovement(
                tenantId, transferDate, "EGG", null, grade.getId(), to.getId(), null, null,
                "TRANSFER_IN", BigDecimal.valueOf(qty), BigDecimal.ZERO,
                "GODOWN_TRANSFER", saved.getId(), "From " + from.getName());

        return new EggTransferView(
                saved.getId(), transferDate, from.getId(), from.getName(),
                to.getId(), to.getName(), grade.getId(), grade.getName(), qty, saved.getNotes());
    }

    @Transactional
    public void deleteEggTransfer(Integer id) {
        long tenantId = TenantContext.requireTenantId();
        LayerStockTransfer transfer = transferRepo.findByIdAndTenantIdAndIsDeletedFalse(id, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Transfer not found"));
        int qty = transfer.getQty().intValue();
        farmService.adjustEggStock(tenantId, transfer.getToGodownId(), transfer.getEggGradeId(), -qty);
        farmService.adjustEggStock(tenantId, transfer.getFromGodownId(), transfer.getEggGradeId(), qty);
        farmService.recordStockMovement(
                tenantId, transfer.getTransferDate(), "EGG", null, transfer.getEggGradeId(), transfer.getToGodownId(), null, null,
                "ADJUSTMENT", BigDecimal.ZERO, BigDecimal.valueOf(qty), "TRANSFER_REVERSAL", transfer.getId(), "Reversed transfer");
        farmService.recordStockMovement(
                tenantId, transfer.getTransferDate(), "EGG", null, transfer.getEggGradeId(), transfer.getFromGodownId(), null, null,
                "ADJUSTMENT", BigDecimal.valueOf(qty), BigDecimal.ZERO, "TRANSFER_REVERSAL", transfer.getId(), "Reversed transfer");
        transfer.setIsDeleted(true);
        transferRepo.save(transfer);
    }

    // --- Stock Adjustments & Damage Write-offs ---

    @Transactional
    public void recordStockAdjustment(StockAdjustmentRequest req) {
        long tenantId = TenantContext.requireTenantId();
        String itemType = req.itemType() == null ? "" : req.itemType().trim().toUpperCase(Locale.ROOT);
        String moveType = req.movementType() == null ? "" : req.movementType().trim().toUpperCase(Locale.ROOT);
        BigDecimal qty = req.qty();
        if (qty == null || qty.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Quantity must be greater than 0.");
        }
        LocalDate date = req.movementDate() != null ? req.movementDate() : LocalDate.now();
        boolean isAdd = "ADJUSTMENT_IN".equals(moveType);
        boolean isDamage = "DAMAGE".equals(moveType);
        if (!isAdd && !isDamage && !"ADJUSTMENT_OUT".equals(moveType)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Movement type must be ADJUSTMENT_IN, ADJUSTMENT_OUT, or DAMAGE.");
        }

        if ("EGG".equals(itemType)) {
            if (req.godownId() == null || req.eggGradeId() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Godown and egg grade are required.");
            }
            godownRepo.findByIdAndTenantIdAndIsDeletedFalse(req.godownId(), tenantId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Godown not found"));
            gradeRepo.findByIdAndTenantIdAndIsDeletedFalse(req.eggGradeId(), tenantId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Egg grade not found"));
            int eggQty = qty.intValue();
            if (eggQty <= 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Egg quantity must be at least 1.");
            }
            farmService.adjustEggStock(tenantId, req.godownId(), req.eggGradeId(), isAdd ? eggQty : -eggQty);
            farmService.recordStockMovement(
                    tenantId, date, "EGG", null, req.eggGradeId(), req.godownId(), null, null,
                    isDamage ? "DAMAGE" : "ADJUSTMENT",
                    isAdd ? BigDecimal.valueOf(eggQty) : BigDecimal.ZERO,
                    isAdd ? BigDecimal.ZERO : BigDecimal.valueOf(eggQty),
                    "STOCK_ADJUSTMENT", null, req.notes());
            return;
        }

        if (Set.of("FEED", "MEDICINE", "MATERIAL").contains(itemType)) {
            if (req.itemId() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Item is required.");
            }
            LayerItem item = itemRepo.findByIdAndTenantIdAndIsDeletedFalse(req.itemId(), tenantId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Item not found"));
            BigDecimal current = item.getCurrentStock() == null ? BigDecimal.ZERO : item.getCurrentStock();
            BigDecimal updated = isAdd ? current.add(qty) : current.subtract(qty);
            if (updated.compareTo(BigDecimal.ZERO) < 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Insufficient stock for " + item.getName() + " (available: " + current + ").");
            }
            item.setCurrentStock(updated);
            item.setUpdatedAt(LocalDateTime.now());
            itemRepo.save(item);
            farmService.recordStockMovement(
                    tenantId, date, item.getCategory(), item.getId(), null, req.godownId(), null, null,
                    isDamage ? "DAMAGE" : "ADJUSTMENT",
                    isAdd ? qty : BigDecimal.ZERO,
                    isAdd ? BigDecimal.ZERO : qty,
                    "STOCK_ADJUSTMENT", null, req.notes());
            return;
        }

        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported itemType: " + itemType);
    }

    // --- Egg Stock Register & Inventory Reports ---

    @Transactional(readOnly = true)
    public List<EggStockRegisterRow> getEggStockRegister(
            LocalDate fromDate,
            LocalDate toDate,
            Integer godownId,
            Integer gradeId
    ) {
        long tenantId = TenantContext.requireTenantId();
        Map<Integer, LayerGodown> godowns = farmService.mapGodowns(tenantId);
        Map<Integer, LayerEggGrade> grades = mapGrades(tenantId);
        List<LayerStockMovement> eggMoves = stockMoveRepo.findByTenantIdOrderByMovementDateDescIdDesc(tenantId).stream()
                .filter(m -> "EGG".equalsIgnoreCase(m.getItemType()))
                .filter(m -> godownId == null || Objects.equals(godownId, m.getGodownId()))
                .filter(m -> gradeId == null || Objects.equals(gradeId, m.getEggGradeId()))
                .toList();

        record BucketKey(Integer godownId, Integer gradeId) {}
        Map<BucketKey, int[]> buckets = new LinkedHashMap<>();

        for (LayerStockMovement m : eggMoves) {
            if (m.getGodownId() == null || m.getEggGradeId() == null) continue;
            if (toDate != null && m.getMovementDate().isAfter(toDate)) continue;

            BucketKey key = new BucketKey(m.getGodownId(), m.getEggGradeId());
            int[] c = buckets.computeIfAbsent(key, k -> new int[6]); // [opening, production, stockIn, sales, damage, stockOut]
            int inQty = m.getQtyIn() == null ? 0 : m.getQtyIn().intValue();
            int outQty = m.getQtyOut() == null ? 0 : m.getQtyOut().intValue();

            if (fromDate != null && m.getMovementDate().isBefore(fromDate)) {
                c[0] += (inQty - outQty);
                continue;
            }
            String mt = m.getMovementType() == null ? "" : m.getMovementType().toUpperCase(Locale.ROOT);
            switch (mt) {
                case "OPENING" -> c[0] += (inQty - outQty);
                case "PRODUCTION" -> c[1] += inQty;
                case "PURCHASE_IN", "TRANSFER_IN", "GRADE_IN" -> c[2] += inQty;
                case "SALE_OUT" -> c[3] += outQty;
                case "DAMAGE" -> c[4] += outQty;
                case "TRANSFER_OUT", "GRADE_OUT" -> c[5] += outQty;
                default -> {
                    c[2] += inQty;
                    c[5] += outQty;
                }
            }
        }

        List<EggStockRegisterRow> rows = new ArrayList<>();
        for (Map.Entry<BucketKey, int[]> entry : buckets.entrySet()) {
            int[] c = entry.getValue();
            int closing = c[0] + c[1] + c[2] - c[3] - c[4] - c[5];
            LayerGodown g = godowns.get(entry.getKey().godownId());
            LayerEggGrade gr = grades.get(entry.getKey().gradeId());
            rows.add(new EggStockRegisterRow(
                    entry.getKey().godownId(),
                    g != null ? g.getName() : "Godown #" + entry.getKey().godownId(),
                    entry.getKey().gradeId(),
                    gr != null ? gr.getName() : "Grade #" + entry.getKey().gradeId(),
                    gr != null && Boolean.TRUE.equals(gr.getIsDamage()),
                    c[0], c[1], c[2], c[3], c[4], c[5], closing
            ));
        }
        rows.sort(Comparator.comparing(EggStockRegisterRow::godownName).thenComparing(EggStockRegisterRow::eggGradeName));
        return rows;
    }

    @Transactional(readOnly = true)
    public InventoryOverviewView getInventoryOverview() {
        long tenantId = TenantContext.requireTenantId();
        List<EggStockView> eggStock = farmService.listEggStock();
        int totalEggs = eggStock.stream().mapToInt(EggStockView::qty).sum();
        int damagedEggs = eggStock.stream().filter(EggStockView::isDamage).mapToInt(EggStockView::qty).sum();
        int saleableEggs = totalEggs - damagedEggs;

        List<LayerItem> items = itemRepo.findByTenantIdAndIsDeletedFalseOrderByCategoryAscNameAsc(tenantId);
        List<LayerStockMovement> allMoves = stockMoveRepo.findByTenantIdOrderByMovementDateDescIdDesc(tenantId);
        Map<Integer, List<LayerStockMovement>> movesByItem = new HashMap<>();
        for (LayerStockMovement m : allMoves) {
            if (m.getItemId() != null) {
                movesByItem.computeIfAbsent(m.getItemId(), k -> new ArrayList<>()).add(m);
            }
        }

        List<ItemInventoryRow> itemRows = new ArrayList<>();
        for (LayerItem item : items) {
            BigDecimal opening = BigDecimal.ZERO;
            BigDecimal purchaseIn = BigDecimal.ZERO;
            BigDecimal consumed = BigDecimal.ZERO;
            BigDecimal adjNet = BigDecimal.ZERO;
            for (LayerStockMovement m : movesByItem.getOrDefault(item.getId(), List.of())) {
                BigDecimal in = m.getQtyIn() == null ? BigDecimal.ZERO : m.getQtyIn();
                BigDecimal out = m.getQtyOut() == null ? BigDecimal.ZERO : m.getQtyOut();
                String mt = m.getMovementType() == null ? "" : m.getMovementType().toUpperCase(Locale.ROOT);
                switch (mt) {
                    case "OPENING" -> opening = opening.add(in).subtract(out);
                    case "PURCHASE_IN" -> purchaseIn = purchaseIn.add(in);
                    case "CONSUMPTION" -> consumed = consumed.add(out);
                    default -> adjNet = adjNet.add(in).subtract(out);
                }
            }
            BigDecimal closing = item.getCurrentStock() == null ? BigDecimal.ZERO : item.getCurrentStock();
            BigDecimal minAlert = item.getMinStockAlert() == null ? BigDecimal.ZERO : item.getMinStockAlert();
            boolean low = minAlert.compareTo(BigDecimal.ZERO) > 0 && closing.compareTo(minAlert) <= 0;
            itemRows.add(new ItemInventoryRow(
                    item.getId(), item.getSku(), item.getName(), item.getCategory(), item.getUnit(),
                    opening, purchaseIn, consumed, adjNet, closing, minAlert, low));
        }

        List<ItemInventoryRow> lowStockItems = itemRows.stream().filter(ItemInventoryRow::lowStock).toList();
        return new InventoryOverviewView(
                totalEggs, saleableEggs, damagedEggs, eggStock, itemRows, lowStockItems, farmService.listBirdAllocations());
    }

    @Transactional(readOnly = true)
    public List<StockMovementView> listStockMovements(LocalDate fromDate, LocalDate toDate, String itemType) {
        long tenantId = TenantContext.requireTenantId();
        Map<Integer, LayerGodown> godowns = farmService.mapGodowns(tenantId);
        Map<Integer, LayerShed> sheds = farmService.mapSheds(tenantId);
        Map<Integer, LayerBirdBatch> batches = farmService.mapBatches(tenantId);
        Map<Integer, LayerItem> items = farmService.mapItems(tenantId);
        Map<Integer, LayerEggGrade> grades = mapGrades(tenantId);

        String typeFilter = itemType == null ? "" : itemType.trim().toUpperCase(Locale.ROOT);
        return stockMoveRepo.findByTenantIdOrderByMovementDateDescIdDesc(tenantId).stream()
                .filter(m -> fromDate == null || !m.getMovementDate().isBefore(fromDate))
                .filter(m -> toDate == null || !m.getMovementDate().isAfter(toDate))
                .filter(m -> typeFilter.isEmpty() || typeFilter.equalsIgnoreCase(m.getItemType()))
                .map(m -> {
                    String itemLabel;
                    if ("EGG".equalsIgnoreCase(m.getItemType())) {
                        LayerEggGrade gr = m.getEggGradeId() != null ? grades.get(m.getEggGradeId()) : null;
                        itemLabel = "Eggs — " + (gr != null ? gr.getName() : "Grade");
                    } else if ("BIRD".equalsIgnoreCase(m.getItemType())) {
                        LayerBirdBatch b = m.getBatchId() != null ? batches.get(m.getBatchId()) : null;
                        itemLabel = "Birds" + (b != null ? " (" + b.getBatchCode() + ")" : "");
                    } else {
                        LayerItem it = m.getItemId() != null ? items.get(m.getItemId()) : null;
                        itemLabel = it != null ? it.getName() + " (" + it.getUnit() + ")" : m.getItemType();
                    }
                    String locationLabel = m.getGodownId() != null && godowns.get(m.getGodownId()) != null
                            ? godowns.get(m.getGodownId()).getName()
                            : (m.getShedId() != null && sheds.get(m.getShedId()) != null ? sheds.get(m.getShedId()).getName() : "—");
                    return new StockMovementView(
                            m.getId(),
                            m.getMovementDate(),
                            m.getItemType(),
                            itemLabel,
                            locationLabel,
                            m.getMovementType(),
                            m.getQtyIn(),
                            m.getQtyOut(),
                            m.getSourceType(),
                            m.getNotes()
                    );
                })
                .toList();
    }

    private Map<Integer, LayerEggGrade> mapGrades(long tenantId) {
        Map<Integer, LayerEggGrade> map = new HashMap<>();
        gradeRepo.findByTenantIdAndIsDeletedFalseOrderBySortOrderAscIdAsc(tenantId)
                .forEach(g -> map.put(g.getId(), g));
        return map;
    }
}
