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
public class LayerFarmService {
    private static final String UNGRADED_GRADE_NAME = "Ungraded";
    private static final Set<String> ITEM_CATEGORIES = Set.of("FEED", "MEDICINE", "MATERIAL");

    private final LayerShedRepository shedRepo;
    private final LayerGodownRepository godownRepo;
    private final LayerItemRepository itemRepo;
    private final LayerEggGradeRepository eggGradeRepo;
    private final LayerBirdBatchRepository batchRepo;
    private final LayerBirdShedStockRepository birdShedStockRepo;
    private final LayerBirdMovementRepository birdMovementRepo;
    private final LayerFeedConsumptionRepository feedRepo;
    private final LayerMedicineConsumptionRepository medicineRepo;
    private final LayerEggProductionRepository eggProdRepo;
    private final LayerEggStockRepository eggStockRepo;
    private final LayerStockMovementRepository stockMoveRepo;

    public LayerFarmService(
            LayerShedRepository shedRepo,
            LayerGodownRepository godownRepo,
            LayerItemRepository itemRepo,
            LayerEggGradeRepository eggGradeRepo,
            LayerBirdBatchRepository batchRepo,
            LayerBirdShedStockRepository birdShedStockRepo,
            LayerBirdMovementRepository birdMovementRepo,
            LayerFeedConsumptionRepository feedRepo,
            LayerMedicineConsumptionRepository medicineRepo,
            LayerEggProductionRepository eggProdRepo,
            LayerEggStockRepository eggStockRepo,
            LayerStockMovementRepository stockMoveRepo
    ) {
        this.shedRepo = shedRepo;
        this.godownRepo = godownRepo;
        this.itemRepo = itemRepo;
        this.eggGradeRepo = eggGradeRepo;
        this.batchRepo = batchRepo;
        this.birdShedStockRepo = birdShedStockRepo;
        this.birdMovementRepo = birdMovementRepo;
        this.feedRepo = feedRepo;
        this.medicineRepo = medicineRepo;
        this.eggProdRepo = eggProdRepo;
        this.eggStockRepo = eggStockRepo;
        this.stockMoveRepo = stockMoveRepo;
    }

    // --- Sheds ---

    @Transactional(readOnly = true)
    public List<LayerShed> listSheds() {
        return shedRepo.findByTenantIdAndIsDeletedFalseOrderByNameAsc(TenantContext.requireTenantId());
    }

    @Transactional
    public LayerShed saveShed(ShedRequest req) {
        long tenantId = TenantContext.requireTenantId();
        String code = requireText(req.code(), "Shed code is required.");
        String name = requireText(req.name(), "Shed name is required.");
        LocalDateTime now = LocalDateTime.now();
        LayerShed entity = req.id() != null
                ? shedRepo.findByIdAndTenantIdAndIsDeletedFalse(req.id(), tenantId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Shed not found"))
                : new LayerShed();
        entity.setTenantId(tenantId);
        entity.setCode(code);
        entity.setName(name);
        entity.setCapacity(req.capacity() == null ? 0 : Math.max(0, req.capacity()));
        entity.setLocation(trimOrNull(req.location()));
        entity.setIsActive(req.isActive() == null || req.isActive());
        entity.setIsDeleted(false);
        if (entity.getCreatedAt() == null) entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        return shedRepo.save(entity);
    }

    @Transactional
    public void deleteShed(Integer id) {
        long tenantId = TenantContext.requireTenantId();
        LayerShed shed = shedRepo.findByIdAndTenantIdAndIsDeletedFalse(id, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Shed not found"));
        shed.setIsDeleted(true);
        shed.setIsActive(false);
        shed.setUpdatedAt(LocalDateTime.now());
        shedRepo.save(shed);
    }

    // --- Godowns ---

    @Transactional(readOnly = true)
    public List<LayerGodown> listGodowns() {
        return godownRepo.findByTenantIdAndIsDeletedFalseOrderByNameAsc(TenantContext.requireTenantId());
    }

    @Transactional
    public LayerGodown saveGodown(GodownRequest req) {
        long tenantId = TenantContext.requireTenantId();
        String code = requireText(req.code(), "Godown code is required.");
        String name = requireText(req.name(), "Godown name is required.");
        LocalDateTime now = LocalDateTime.now();
        LayerGodown entity = req.id() != null
                ? godownRepo.findByIdAndTenantIdAndIsDeletedFalse(req.id(), tenantId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Godown not found"))
                : new LayerGodown();
        entity.setTenantId(tenantId);
        entity.setCode(code);
        entity.setName(name);
        entity.setLocation(trimOrNull(req.location()));
        entity.setIsActive(req.isActive() == null || req.isActive());
        entity.setIsDeleted(false);
        if (entity.getCreatedAt() == null) entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        return godownRepo.save(entity);
    }

    @Transactional
    public void deleteGodown(Integer id) {
        long tenantId = TenantContext.requireTenantId();
        LayerGodown godown = godownRepo.findByIdAndTenantIdAndIsDeletedFalse(id, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Godown not found"));
        godown.setIsDeleted(true);
        godown.setIsActive(false);
        godown.setUpdatedAt(LocalDateTime.now());
        godownRepo.save(godown);
    }

    // --- Feed, Medicine & Material Items ---

    @Transactional(readOnly = true)
    public List<LayerItem> listItems(String category) {
        long tenantId = TenantContext.requireTenantId();
        if (category == null || category.isBlank()) {
            return itemRepo.findByTenantIdAndIsDeletedFalseOrderByCategoryAscNameAsc(tenantId);
        }
        return itemRepo.findByTenantIdAndCategoryAndIsDeletedFalseOrderByNameAsc(
                tenantId, category.trim().toUpperCase(Locale.ROOT));
    }

    @Transactional
    public LayerItem saveItem(ItemRequest req) {
        long tenantId = TenantContext.requireTenantId();
        String name = requireText(req.name(), "Item name is required.");
        String category = requireText(req.category(), "Item category is required.").toUpperCase(Locale.ROOT);
        if (!ITEM_CATEGORIES.contains(category)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Category must be FEED, MEDICINE, or MATERIAL.");
        }
        String unit = requireText(req.unit(), "Unit is required.");
        LocalDateTime now = LocalDateTime.now();
        boolean isNew = req.id() == null;
        LayerItem entity = isNew
                ? new LayerItem()
                : itemRepo.findByIdAndTenantIdAndIsDeletedFalse(req.id(), tenantId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Item not found"));

        entity.setTenantId(tenantId);
        entity.setSku(trimOrNull(req.sku()));
        entity.setName(name);
        entity.setCategory(category);
        entity.setUnit(unit);
        entity.setMinStockAlert(req.minStockAlert() == null ? BigDecimal.ZERO : req.minStockAlert().max(BigDecimal.ZERO));
        entity.setIsActive(req.isActive() == null || req.isActive());
        entity.setIsDeleted(false);
        if (isNew) {
            BigDecimal opening = req.openingStock() == null ? BigDecimal.ZERO : req.openingStock().max(BigDecimal.ZERO);
            entity.setOpeningStock(opening);
            entity.setCurrentStock(opening);
            entity.setCreatedAt(now);
        }
        entity.setUpdatedAt(now);
        LayerItem saved = itemRepo.save(entity);
        if (isNew && saved.getOpeningStock().compareTo(BigDecimal.ZERO) > 0) {
            recordStockMovement(
                    tenantId, LocalDate.now(), category, saved.getId(), null, null, null, null,
                    "OPENING", saved.getOpeningStock(), BigDecimal.ZERO, "ITEM_OPENING", saved.getId(),
                    "Opening stock for " + saved.getName());
        }
        return saved;
    }

    @Transactional
    public void deleteItem(Integer id) {
        long tenantId = TenantContext.requireTenantId();
        LayerItem item = itemRepo.findByIdAndTenantIdAndIsDeletedFalse(id, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Item not found"));
        item.setIsDeleted(true);
        item.setIsActive(false);
        item.setUpdatedAt(LocalDateTime.now());
        itemRepo.save(item);
    }

    // --- Egg Grades ---

    @Transactional
    public List<LayerEggGrade> listEggGrades() {
        long tenantId = TenantContext.requireTenantId();
        ensureDefaultEggGrades(tenantId);
        return eggGradeRepo.findByTenantIdAndIsDeletedFalseOrderBySortOrderAscIdAsc(tenantId);
    }

    @Transactional
    public LayerEggGrade saveEggGrade(EggGradeRequest req) {
        long tenantId = TenantContext.requireTenantId();
        String name = requireText(req.name(), "Egg grade name is required.");
        LocalDateTime now = LocalDateTime.now();
        LayerEggGrade entity = req.id() != null
                ? eggGradeRepo.findByIdAndTenantIdAndIsDeletedFalse(req.id(), tenantId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Egg grade not found"))
                : new LayerEggGrade();
        entity.setTenantId(tenantId);
        entity.setName(name);
        entity.setSortOrder(req.sortOrder() == null ? 10 : req.sortOrder());
        entity.setIsDamage(Boolean.TRUE.equals(req.isDamage()));
        if (entity.getIsSystem() == null) entity.setIsSystem(false);
        entity.setIsActive(req.isActive() == null || req.isActive());
        entity.setIsDeleted(false);
        if (entity.getCreatedAt() == null) entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        return eggGradeRepo.save(entity);
    }

    @Transactional
    public void deleteEggGrade(Integer id) {
        long tenantId = TenantContext.requireTenantId();
        LayerEggGrade grade = eggGradeRepo.findByIdAndTenantIdAndIsDeletedFalse(id, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Egg grade not found"));
        if (Boolean.TRUE.equals(grade.getIsSystem())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "System egg grade cannot be deleted.");
        }
        grade.setIsDeleted(true);
        grade.setIsActive(false);
        grade.setUpdatedAt(LocalDateTime.now());
        eggGradeRepo.save(grade);
    }

    LayerEggGrade ensureUngradedGrade(long tenantId) {
        ensureDefaultEggGrades(tenantId);
        return eggGradeRepo.findByTenantIdAndNameIgnoreCaseAndIsDeletedFalse(tenantId, UNGRADED_GRADE_NAME)
                .orElseGet(() -> createGrade(tenantId, UNGRADED_GRADE_NAME, 0, false, true));
    }

    private void ensureDefaultEggGrades(long tenantId) {
        if (!eggGradeRepo.findByTenantIdAndIsDeletedFalseOrderBySortOrderAscIdAsc(tenantId).isEmpty()) {
            return;
        }
        createGrade(tenantId, UNGRADED_GRADE_NAME, 0, false, true);
        createGrade(tenantId, "Large", 1, false, false);
        createGrade(tenantId, "Medium", 2, false, false);
        createGrade(tenantId, "Small", 3, false, false);
        createGrade(tenantId, "Peewee", 4, false, false);
        createGrade(tenantId, "Cracked", 5, true, false);
        createGrade(tenantId, "Damaged", 6, true, false);
    }

    private LayerEggGrade createGrade(long tenantId, String name, int sortOrder, boolean isDamage, boolean isSystem) {
        LocalDateTime now = LocalDateTime.now();
        LayerEggGrade g = new LayerEggGrade();
        g.setTenantId(tenantId);
        g.setName(name);
        g.setSortOrder(sortOrder);
        g.setIsDamage(isDamage);
        g.setIsSystem(isSystem);
        g.setIsActive(true);
        g.setIsDeleted(false);
        g.setCreatedAt(now);
        g.setUpdatedAt(now);
        return eggGradeRepo.save(g);
    }

    // --- Bird Management ---

    @Transactional(readOnly = true)
    public List<LayerBirdBatch> listBatches() {
        return batchRepo.findByTenantIdAndIsDeletedFalseOrderByPlacementDateDescIdDesc(TenantContext.requireTenantId());
    }

    @Transactional(readOnly = true)
    public List<BirdAllocationView> listBirdAllocations() {
        long tenantId = TenantContext.requireTenantId();
        Map<Integer, LayerBirdBatch> batches = mapBatches(tenantId);
        Map<Integer, LayerShed> sheds = mapSheds(tenantId);
        return birdShedStockRepo.findByTenantIdOrderByBatchIdAscShedIdAsc(tenantId).stream()
                .filter(s -> s.getLiveQty() != null && s.getLiveQty() > 0)
                .map(s -> {
                    LayerBirdBatch b = batches.get(s.getBatchId());
                    LayerShed sh = sheds.get(s.getShedId());
                    return new BirdAllocationView(
                            s.getId(),
                            s.getBatchId(),
                            b != null ? b.getBatchCode() : "#" + s.getBatchId(),
                            b != null ? b.getBreed() : null,
                            s.getShedId(),
                            sh != null ? sh.getCode() : "",
                            sh != null ? sh.getName() : "Shed #" + s.getShedId(),
                            s.getLiveQty()
                    );
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public List<BirdMovementView> listBirdMovements(Integer batchId) {
        long tenantId = TenantContext.requireTenantId();
        Map<Integer, LayerBirdBatch> batches = mapBatches(tenantId);
        Map<Integer, LayerShed> sheds = mapSheds(tenantId);
        List<LayerBirdMovement> list = batchId != null
                ? birdMovementRepo.findByTenantIdAndBatchIdAndIsDeletedFalseOrderByMovementDateDescIdDesc(tenantId, batchId)
                : birdMovementRepo.findByTenantIdAndIsDeletedFalseOrderByMovementDateDescIdDesc(tenantId);
        return list.stream().map(m -> {
            LayerBirdBatch b = batches.get(m.getBatchId());
            LayerShed from = m.getFromShedId() != null ? sheds.get(m.getFromShedId()) : null;
            LayerShed to = m.getToShedId() != null ? sheds.get(m.getToShedId()) : null;
            return new BirdMovementView(
                    m.getId(),
                    m.getBatchId(),
                    b != null ? b.getBatchCode() : "#" + m.getBatchId(),
                    m.getMovementType(),
                    m.getFromShedId(),
                    from != null ? from.getName() : null,
                    m.getToShedId(),
                    to != null ? to.getName() : null,
                    m.getQty(),
                    m.getMovementDate(),
                    m.getNotes()
            );
        }).toList();
    }

    @Transactional
    public LayerBirdBatch createBatch(CreateBatchRequest req) {
        long tenantId = TenantContext.requireTenantId();
        String batchCode = requireText(req.batchCode(), "Batch code is required.");
        if (req.shedId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Initial shed is required.");
        }
        LayerShed shed = shedRepo.findByIdAndTenantIdAndIsDeletedFalse(req.shedId(), tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Shed not found"));
        int qty = req.initialQty() == null ? 0 : req.initialQty();
        if (qty <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Initial bird quantity must be greater than 0.");
        }
        LocalDate placementDate = req.placementDate() != null ? req.placementDate() : LocalDate.now();
        LocalDateTime now = LocalDateTime.now();

        LayerBirdBatch batch = new LayerBirdBatch();
        batch.setTenantId(tenantId);
        batch.setBatchCode(batchCode);
        batch.setBreed(trimOrNull(req.breed()));
        batch.setPlacementDate(placementDate);
        batch.setInitialQty(qty);
        batch.setCurrentQty(qty);
        batch.setStatus("ACTIVE");
        batch.setNotes(trimOrNull(req.notes()));
        batch.setIsActive(true);
        batch.setIsDeleted(false);
        batch.setCreatedAt(now);
        batch.setUpdatedAt(now);
        LayerBirdBatch saved = batchRepo.save(batch);

        adjustBirdShedStock(tenantId, saved.getId(), shed.getId(), qty);

        LayerBirdMovement move = saveBirdMovement(
                tenantId, saved.getId(), "INWARD", null, shed.getId(), qty, placementDate,
                req.notes() != null ? req.notes() : "Initial batch placement");
        recordStockMovement(
                tenantId, placementDate, "BIRD", null, null, null, shed.getId(), saved.getId(),
                "OPENING", BigDecimal.valueOf(qty), BigDecimal.ZERO, "BIRD_MOVEMENT", move.getId(),
                "Initial placement: " + batchCode);
        return saved;
    }

    @Transactional
    public BirdMovementView recordBirdMovement(BirdMovementRequest req) {
        long tenantId = TenantContext.requireTenantId();
        if (req.batchId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Batch is required.");
        }
        LayerBirdBatch batch = batchRepo.findByIdAndTenantIdAndIsDeletedFalse(req.batchId(), tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Batch not found"));
        String type = requireText(req.movementType(), "Movement type is required.").toUpperCase(Locale.ROOT);
        int qty = req.qty() == null ? 0 : req.qty();
        if (qty <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Quantity must be greater than 0.");
        }
        LocalDate moveDate = req.movementDate() != null ? req.movementDate() : LocalDate.now();
        Integer fromShedId = req.fromShedId();
        Integer toShedId = req.toShedId();
        LayerBirdMovement move;

        switch (type) {
            case "INWARD" -> {
                if (toShedId == null) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Target shed is required for inward.");
                }
                LayerShed shed = requireShed(toShedId, tenantId);
                adjustBirdShedStock(tenantId, batch.getId(), shed.getId(), qty);
                batch.setInitialQty((batch.getInitialQty() == null ? 0 : batch.getInitialQty()) + qty);
                batch.setCurrentQty((batch.getCurrentQty() == null ? 0 : batch.getCurrentQty()) + qty);
                batch.setUpdatedAt(LocalDateTime.now());
                batchRepo.save(batch);
                move = saveBirdMovement(tenantId, batch.getId(), "INWARD", null, shed.getId(), qty, moveDate, req.notes());
                recordStockMovement(tenantId, moveDate, "BIRD", null, null, null, shed.getId(), batch.getId(),
                        "PURCHASE_IN", BigDecimal.valueOf(qty), BigDecimal.ZERO, "BIRD_MOVEMENT", move.getId(), req.notes());
            }
            case "MORTALITY" -> {
                if (fromShedId == null) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Shed is required for mortality.");
                }
                LayerShed shed = requireShed(fromShedId, tenantId);
                adjustBirdShedStock(tenantId, batch.getId(), shed.getId(), -qty);
                int newQty = Math.max(0, (batch.getCurrentQty() == null ? 0 : batch.getCurrentQty()) - qty);
                batch.setCurrentQty(newQty);
                batch.setUpdatedAt(LocalDateTime.now());
                batchRepo.save(batch);
                move = saveBirdMovement(tenantId, batch.getId(), "MORTALITY", shed.getId(), null, qty, moveDate, req.notes());
                recordStockMovement(tenantId, moveDate, "BIRD", null, null, null, shed.getId(), batch.getId(),
                        "MORTALITY", BigDecimal.ZERO, BigDecimal.valueOf(qty), "BIRD_MOVEMENT", move.getId(), req.notes());
            }
            case "TRANSFER" -> {
                if (fromShedId == null || toShedId == null) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Both source and destination sheds are required.");
                }
                if (Objects.equals(fromShedId, toShedId)) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Source and destination sheds must be different.");
                }
                LayerShed fromShed = requireShed(fromShedId, tenantId);
                LayerShed toShed = requireShed(toShedId, tenantId);
                adjustBirdShedStock(tenantId, batch.getId(), fromShed.getId(), -qty);
                adjustBirdShedStock(tenantId, batch.getId(), toShed.getId(), qty);
                // Bird transfers between sheds never change overall batch/farm live bird stock.
                move = saveBirdMovement(tenantId, batch.getId(), "TRANSFER", fromShed.getId(), toShed.getId(), qty, moveDate, req.notes());
                recordStockMovement(tenantId, moveDate, "BIRD", null, null, null, fromShed.getId(), batch.getId(),
                        "TRANSFER_OUT", BigDecimal.ZERO, BigDecimal.valueOf(qty), "BIRD_MOVEMENT", move.getId(), req.notes());
                recordStockMovement(tenantId, moveDate, "BIRD", null, null, null, toShed.getId(), batch.getId(),
                        "TRANSFER_IN", BigDecimal.valueOf(qty), BigDecimal.ZERO, "BIRD_MOVEMENT", move.getId(), req.notes());
            }
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported movementType: " + type);
        }

        Map<Integer, LayerShed> sheds = mapSheds(tenantId);
        return new BirdMovementView(
                move.getId(),
                batch.getId(),
                batch.getBatchCode(),
                move.getMovementType(),
                move.getFromShedId(),
                move.getFromShedId() != null && sheds.get(move.getFromShedId()) != null ? sheds.get(move.getFromShedId()).getName() : null,
                move.getToShedId(),
                move.getToShedId() != null && sheds.get(move.getToShedId()) != null ? sheds.get(move.getToShedId()).getName() : null,
                move.getQty(),
                move.getMovementDate(),
                move.getNotes()
        );
    }

    // --- Feed Consumption ---

    @Transactional(readOnly = true)
    public List<ConsumptionView> listFeedConsumptions() {
        long tenantId = TenantContext.requireTenantId();
        Map<Integer, LayerShed> sheds = mapSheds(tenantId);
        Map<Integer, LayerBirdBatch> batches = mapBatches(tenantId);
        Map<Integer, LayerItem> items = mapItems(tenantId);
        return feedRepo.findByTenantIdAndIsDeletedFalseOrderByLogDateDescIdDesc(tenantId).stream()
                .map(c -> toConsumptionView(c.getId(), c.getLogDate(), c.getShedId(), c.getBatchId(), c.getItemId(), c.getQty(), c.getNotes(), sheds, batches, items))
                .toList();
    }

    @Transactional
    public ConsumptionView recordFeedConsumption(ConsumptionRequest req) {
        long tenantId = TenantContext.requireTenantId();
        LayerShed shed = requireShed(req.shedId(), tenantId);
        LayerBirdBatch batch = req.batchId() != null
                ? batchRepo.findByIdAndTenantIdAndIsDeletedFalse(req.batchId(), tenantId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Batch not found"))
                : null;
        LayerItem item = requireItem(req.itemId(), tenantId, "FEED");
        BigDecimal qty = requirePositiveQty(req.qty(), "Feed quantity must be greater than 0.");
        deductItemStock(item, qty);

        LocalDate logDate = req.logDate() != null ? req.logDate() : LocalDate.now();
        LayerFeedConsumption entry = new LayerFeedConsumption();
        entry.setTenantId(tenantId);
        entry.setLogDate(logDate);
        entry.setShedId(shed.getId());
        entry.setBatchId(batch != null ? batch.getId() : null);
        entry.setItemId(item.getId());
        entry.setQty(qty);
        entry.setNotes(trimOrNull(req.notes()));
        entry.setIsDeleted(false);
        entry.setCreatedAt(LocalDateTime.now());
        LayerFeedConsumption saved = feedRepo.save(entry);

        recordStockMovement(
                tenantId, logDate, "FEED", item.getId(), null, null, shed.getId(),
                batch != null ? batch.getId() : null,
                "CONSUMPTION", BigDecimal.ZERO, qty, "FEED_CONSUMPTION", saved.getId(), req.notes());

        return new ConsumptionView(
                saved.getId(), logDate, shed.getId(), shed.getName(),
                batch != null ? batch.getId() : null, batch != null ? batch.getBatchCode() : null,
                item.getId(), item.getName(), item.getUnit(), qty, saved.getNotes());
    }

    @Transactional
    public void deleteFeedConsumption(Integer id) {
        long tenantId = TenantContext.requireTenantId();
        LayerFeedConsumption entry = feedRepo.findByIdAndTenantIdAndIsDeletedFalse(id, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Feed consumption record not found"));
        LayerItem item = itemRepo.findByIdAndTenantIdAndIsDeletedFalse(entry.getItemId(), tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Feed item not found"));
        item.setCurrentStock(item.getCurrentStock().add(entry.getQty()));
        item.setUpdatedAt(LocalDateTime.now());
        itemRepo.save(item);
        entry.setIsDeleted(true);
        feedRepo.save(entry);
        recordStockMovement(
                tenantId, entry.getLogDate(), "FEED", item.getId(), null, null, entry.getShedId(), entry.getBatchId(),
                "ADJUSTMENT", entry.getQty(), BigDecimal.ZERO, "FEED_REVERSAL", entry.getId(), "Reversed deleted feed entry");
    }

    // --- Medicine Consumption ---

    @Transactional(readOnly = true)
    public List<ConsumptionView> listMedicineConsumptions() {
        long tenantId = TenantContext.requireTenantId();
        Map<Integer, LayerShed> sheds = mapSheds(tenantId);
        Map<Integer, LayerBirdBatch> batches = mapBatches(tenantId);
        Map<Integer, LayerItem> items = mapItems(tenantId);
        return medicineRepo.findByTenantIdAndIsDeletedFalseOrderByLogDateDescIdDesc(tenantId).stream()
                .map(c -> toConsumptionView(c.getId(), c.getLogDate(), c.getShedId(), c.getBatchId(), c.getItemId(), c.getQty(), c.getNotes(), sheds, batches, items))
                .toList();
    }

    @Transactional
    public ConsumptionView recordMedicineConsumption(ConsumptionRequest req) {
        long tenantId = TenantContext.requireTenantId();
        LayerShed shed = requireShed(req.shedId(), tenantId);
        LayerBirdBatch batch = req.batchId() != null
                ? batchRepo.findByIdAndTenantIdAndIsDeletedFalse(req.batchId(), tenantId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Batch not found"))
                : null;
        LayerItem item = requireItem(req.itemId(), tenantId, "MEDICINE");
        BigDecimal qty = requirePositiveQty(req.qty(), "Medicine quantity must be greater than 0.");
        deductItemStock(item, qty);

        LocalDate logDate = req.logDate() != null ? req.logDate() : LocalDate.now();
        LayerMedicineConsumption entry = new LayerMedicineConsumption();
        entry.setTenantId(tenantId);
        entry.setLogDate(logDate);
        entry.setShedId(shed.getId());
        entry.setBatchId(batch != null ? batch.getId() : null);
        entry.setItemId(item.getId());
        entry.setQty(qty);
        entry.setNotes(trimOrNull(req.notes()));
        entry.setIsDeleted(false);
        entry.setCreatedAt(LocalDateTime.now());
        LayerMedicineConsumption saved = medicineRepo.save(entry);

        recordStockMovement(
                tenantId, logDate, "MEDICINE", item.getId(), null, null, shed.getId(),
                batch != null ? batch.getId() : null,
                "CONSUMPTION", BigDecimal.ZERO, qty, "MEDICINE_CONSUMPTION", saved.getId(), req.notes());

        return new ConsumptionView(
                saved.getId(), logDate, shed.getId(), shed.getName(),
                batch != null ? batch.getId() : null, batch != null ? batch.getBatchCode() : null,
                item.getId(), item.getName(), item.getUnit(), qty, saved.getNotes());
    }

    @Transactional
    public void deleteMedicineConsumption(Integer id) {
        long tenantId = TenantContext.requireTenantId();
        LayerMedicineConsumption entry = medicineRepo.findByIdAndTenantIdAndIsDeletedFalse(id, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Medicine consumption record not found"));
        LayerItem item = itemRepo.findByIdAndTenantIdAndIsDeletedFalse(entry.getItemId(), tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Medicine item not found"));
        item.setCurrentStock(item.getCurrentStock().add(entry.getQty()));
        item.setUpdatedAt(LocalDateTime.now());
        itemRepo.save(item);
        entry.setIsDeleted(true);
        medicineRepo.save(entry);
        recordStockMovement(
                tenantId, entry.getLogDate(), "MEDICINE", item.getId(), null, null, entry.getShedId(), entry.getBatchId(),
                "ADJUSTMENT", entry.getQty(), BigDecimal.ZERO, "MEDICINE_REVERSAL", entry.getId(), "Reversed deleted medicine entry");
    }

    // --- Egg Production ---

    @Transactional(readOnly = true)
    public List<EggProductionView> listEggProductions() {
        long tenantId = TenantContext.requireTenantId();
        Map<Integer, LayerShed> sheds = mapSheds(tenantId);
        Map<Integer, LayerBirdBatch> batches = mapBatches(tenantId);
        Map<Integer, LayerGodown> godowns = mapGodowns(tenantId);
        return eggProdRepo.findByTenantIdAndIsDeletedFalseOrderByProductionDateDescIdDesc(tenantId).stream()
                .map(p -> {
                    LayerShed shed = sheds.get(p.getShedId());
                    LayerBirdBatch batch = p.getBatchId() != null ? batches.get(p.getBatchId()) : null;
                    LayerGodown godown = godowns.get(p.getGodownId());
                    return new EggProductionView(
                            p.getId(),
                            p.getProductionDate(),
                            p.getShedId(),
                            shed != null ? shed.getName() : "Shed #" + p.getShedId(),
                            p.getBatchId(),
                            batch != null ? batch.getBatchCode() : null,
                            p.getGodownId(),
                            godown != null ? godown.getName() : "Godown #" + p.getGodownId(),
                            p.getTotalEggs(),
                            p.getNotes()
                    );
                })
                .toList();
    }

    @Transactional
    public EggProductionView recordEggProduction(EggProductionRequest req) {
        long tenantId = TenantContext.requireTenantId();
        LayerShed shed = requireShed(req.shedId(), tenantId);
        LayerBirdBatch batch = req.batchId() != null
                ? batchRepo.findByIdAndTenantIdAndIsDeletedFalse(req.batchId(), tenantId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Batch not found"))
                : null;
        if (req.godownId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Destination godown is required.");
        }
        LayerGodown godown = godownRepo.findByIdAndTenantIdAndIsDeletedFalse(req.godownId(), tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Godown not found"));
        int totalEggs = req.totalEggs() == null ? 0 : req.totalEggs();
        if (totalEggs <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Total eggs produced must be greater than 0.");
        }

        LocalDate prodDate = req.productionDate() != null ? req.productionDate() : LocalDate.now();
        LayerEggGrade ungraded = ensureUngradedGrade(tenantId);

        LayerEggProduction entry = new LayerEggProduction();
        entry.setTenantId(tenantId);
        entry.setProductionDate(prodDate);
        entry.setShedId(shed.getId());
        entry.setBatchId(batch != null ? batch.getId() : null);
        entry.setGodownId(godown.getId());
        entry.setTotalEggs(totalEggs);
        entry.setNotes(trimOrNull(req.notes()));
        entry.setIsDeleted(false);
        entry.setCreatedAt(LocalDateTime.now());
        LayerEggProduction saved = eggProdRepo.save(entry);

        adjustEggStock(tenantId, godown.getId(), ungraded.getId(), totalEggs);
        recordStockMovement(
                tenantId, prodDate, "EGG", null, ungraded.getId(), godown.getId(), shed.getId(),
                batch != null ? batch.getId() : null,
                "PRODUCTION", BigDecimal.valueOf(totalEggs), BigDecimal.ZERO, "EGG_PRODUCTION", saved.getId(), req.notes());

        return new EggProductionView(
                saved.getId(), prodDate, shed.getId(), shed.getName(),
                batch != null ? batch.getId() : null, batch != null ? batch.getBatchCode() : null,
                godown.getId(), godown.getName(), totalEggs, saved.getNotes());
    }

    @Transactional
    public void deleteEggProduction(Integer id) {
        long tenantId = TenantContext.requireTenantId();
        LayerEggProduction entry = eggProdRepo.findByIdAndTenantIdAndIsDeletedFalse(id, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Egg production entry not found"));
        LayerEggGrade ungraded = ensureUngradedGrade(tenantId);
        adjustEggStock(tenantId, entry.getGodownId(), ungraded.getId(), -entry.getTotalEggs());
        entry.setIsDeleted(true);
        eggProdRepo.save(entry);
        recordStockMovement(
                tenantId, entry.getProductionDate(), "EGG", null, ungraded.getId(), entry.getGodownId(), entry.getShedId(), entry.getBatchId(),
                "ADJUSTMENT", BigDecimal.ZERO, BigDecimal.valueOf(entry.getTotalEggs()), "EGG_PROD_REVERSAL", entry.getId(), "Reversed deleted egg production entry");
    }

    @Transactional(readOnly = true)
    public List<EggStockView> listEggStock() {
        long tenantId = TenantContext.requireTenantId();
        Map<Integer, LayerGodown> godowns = mapGodowns(tenantId);
        Map<Integer, LayerEggGrade> grades = new HashMap<>();
        eggGradeRepo.findByTenantIdAndIsDeletedFalseOrderBySortOrderAscIdAsc(tenantId)
                .forEach(g -> grades.put(g.getId(), g));
        return eggStockRepo.findByTenantIdOrderByGodownIdAscEggGradeIdAsc(tenantId).stream()
                .filter(s -> s.getQty() != null && s.getQty() > 0)
                .map(s -> {
                    LayerEggGrade grade = grades.get(s.getEggGradeId());
                    return new EggStockView(
                            s.getId(),
                            s.getGodownId(),
                            godowns.get(s.getGodownId()) != null ? godowns.get(s.getGodownId()).getName() : "Godown #" + s.getGodownId(),
                            s.getEggGradeId(),
                            grade != null ? grade.getName() : "Grade #" + s.getEggGradeId(),
                            grade != null && Boolean.TRUE.equals(grade.getIsDamage()),
                            s.getQty()
                    );
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public List<LayerStockMovement> listStockMovements() {
        return stockMoveRepo.findByTenantIdOrderByMovementDateDescIdDesc(TenantContext.requireTenantId());
    }

    @Transactional(readOnly = true)
    public DailySummaryView getDailySummary(LocalDate date) {
        long tenantId = TenantContext.requireTenantId();
        LocalDate target = date != null ? date : LocalDate.now();
        int totalLiveBirds = batchRepo.findByTenantIdAndIsDeletedFalseOrderByPlacementDateDescIdDesc(tenantId).stream()
                .mapToInt(b -> b.getCurrentQty() == null ? 0 : b.getCurrentQty())
                .sum();
        List<LayerBirdMovement> movesOnDate = birdMovementRepo.findByTenantIdAndIsDeletedFalseOrderByMovementDateDescIdDesc(tenantId).stream()
                .filter(m -> target.equals(m.getMovementDate()))
                .toList();
        int mortality = movesOnDate.stream().filter(m -> "MORTALITY".equalsIgnoreCase(m.getMovementType())).mapToInt(LayerBirdMovement::getQty).sum();
        int inward = movesOnDate.stream().filter(m -> "INWARD".equalsIgnoreCase(m.getMovementType())).mapToInt(LayerBirdMovement::getQty).sum();
        int eggsProduced = eggProdRepo.findByTenantIdAndIsDeletedFalseOrderByProductionDateDescIdDesc(tenantId).stream()
                .filter(p -> target.equals(p.getProductionDate()))
                .mapToInt(LayerEggProduction::getTotalEggs)
                .sum();
        int totalEggsInStock = eggStockRepo.findByTenantIdOrderByGodownIdAscEggGradeIdAsc(tenantId).stream()
                .mapToInt(s -> s.getQty() == null ? 0 : s.getQty())
                .sum();
        BigDecimal feedConsumed = feedRepo.findByTenantIdAndIsDeletedFalseOrderByLogDateDescIdDesc(tenantId).stream()
                .filter(c -> target.equals(c.getLogDate()))
                .map(LayerFeedConsumption::getQty)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal medConsumed = medicineRepo.findByTenantIdAndIsDeletedFalseOrderByLogDateDescIdDesc(tenantId).stream()
                .filter(c -> target.equals(c.getLogDate()))
                .map(LayerMedicineConsumption::getQty)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        int lowStockCount = (int) itemRepo.findByTenantIdAndIsDeletedFalseOrderByCategoryAscNameAsc(tenantId).stream()
                .filter(i -> i.getMinStockAlert() != null && i.getMinStockAlert().compareTo(BigDecimal.ZERO) > 0
                        && i.getCurrentStock().compareTo(i.getMinStockAlert()) <= 0)
                .count();
        return new DailySummaryView(target, totalLiveBirds, mortality, inward, eggsProduced, totalEggsInStock, feedConsumed, medConsumed, lowStockCount);
    }

    // --- Helpers ---

    void adjustBirdShedStock(long tenantId, Integer batchId, Integer shedId, int delta) {
        LayerBirdShedStock stock = birdShedStockRepo.findByTenantIdAndBatchIdAndShedId(tenantId, batchId, shedId)
                .orElseGet(() -> {
                    LayerBirdShedStock s = new LayerBirdShedStock();
                    s.setTenantId(tenantId);
                    s.setBatchId(batchId);
                    s.setShedId(shedId);
                    s.setLiveQty(0);
                    return s;
                });
        int updated = (stock.getLiveQty() == null ? 0 : stock.getLiveQty()) + delta;
        if (updated < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Insufficient live birds in selected shed (available: " + stock.getLiveQty() + ").");
        }
        stock.setLiveQty(updated);
        stock.setUpdatedAt(LocalDateTime.now());
        birdShedStockRepo.save(stock);
    }

    void adjustEggStock(long tenantId, Integer godownId, Integer gradeId, int delta) {
        LayerEggStock stock = eggStockRepo.findByTenantIdAndGodownIdAndEggGradeId(tenantId, godownId, gradeId)
                .orElseGet(() -> {
                    LayerEggStock s = new LayerEggStock();
                    s.setTenantId(tenantId);
                    s.setGodownId(godownId);
                    s.setEggGradeId(gradeId);
                    s.setQty(0);
                    return s;
                });
        int updated = (stock.getQty() == null ? 0 : stock.getQty()) + delta;
        if (updated < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Insufficient eggs in selected godown & grade (available: " + stock.getQty() + ").");
        }
        stock.setQty(updated);
        stock.setUpdatedAt(LocalDateTime.now());
        eggStockRepo.save(stock);
    }

    LayerBirdMovement saveBirdMovement(
            long tenantId, Integer batchId, String type, Integer fromShedId, Integer toShedId,
            int qty, LocalDate moveDate, String notes
    ) {
        LayerBirdMovement m = new LayerBirdMovement();
        m.setTenantId(tenantId);
        m.setBatchId(batchId);
        m.setMovementType(type);
        m.setFromShedId(fromShedId);
        m.setToShedId(toShedId);
        m.setQty(qty);
        m.setMovementDate(moveDate);
        m.setNotes(trimOrNull(notes));
        m.setIsDeleted(false);
        m.setCreatedAt(LocalDateTime.now());
        return birdMovementRepo.save(m);
    }

    void recordStockMovement(
            long tenantId, LocalDate date, String itemType, Integer itemId, Integer eggGradeId,
            Integer godownId, Integer shedId, Integer batchId, String movementType,
            BigDecimal qtyIn, BigDecimal qtyOut, String sourceType, Integer sourceId, String notes
    ) {
        LayerStockMovement sm = new LayerStockMovement();
        sm.setTenantId(tenantId);
        sm.setMovementDate(date);
        sm.setItemType(itemType);
        sm.setItemId(itemId);
        sm.setEggGradeId(eggGradeId);
        sm.setGodownId(godownId);
        sm.setShedId(shedId);
        sm.setBatchId(batchId);
        sm.setMovementType(movementType);
        sm.setQtyIn(qtyIn != null ? qtyIn : BigDecimal.ZERO);
        sm.setQtyOut(qtyOut != null ? qtyOut : BigDecimal.ZERO);
        sm.setSourceType(sourceType);
        sm.setSourceId(sourceId);
        sm.setNotes(trimOrNull(notes));
        sm.setCreatedAt(LocalDateTime.now());
        stockMoveRepo.save(sm);
    }

    private void deductItemStock(LayerItem item, BigDecimal qty) {
        BigDecimal current = item.getCurrentStock() == null ? BigDecimal.ZERO : item.getCurrentStock();
        if (current.compareTo(qty) < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Insufficient stock for " + item.getName() + " (available: " + current + " " + item.getUnit() + ").");
        }
        item.setCurrentStock(current.subtract(qty));
        item.setUpdatedAt(LocalDateTime.now());
        itemRepo.save(item);
    }

    private LayerShed requireShed(Integer shedId, long tenantId) {
        if (shedId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Shed is required.");
        }
        return shedRepo.findByIdAndTenantIdAndIsDeletedFalse(shedId, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Shed not found"));
    }

    private LayerItem requireItem(Integer itemId, long tenantId, String expectedCategory) {
        if (itemId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, expectedCategory + " item is required.");
        }
        LayerItem item = itemRepo.findByIdAndTenantIdAndIsDeletedFalse(itemId, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Item not found"));
        if (!expectedCategory.equalsIgnoreCase(item.getCategory())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Selected item is not a " + expectedCategory + " item.");
        }
        return item;
    }

    private BigDecimal requirePositiveQty(BigDecimal qty, String message) {
        if (qty == null || qty.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
        return qty;
    }

    private String requireText(String val, String message) {
        if (val == null || val.trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
        return val.trim();
    }

    String trimOrNull(String val) {
        if (val == null) return null;
        String t = val.trim();
        return t.isEmpty() ? null : t;
    }

    Map<Integer, LayerShed> mapSheds(long tenantId) {
        Map<Integer, LayerShed> map = new HashMap<>();
        shedRepo.findByTenantIdAndIsDeletedFalseOrderByNameAsc(tenantId).forEach(s -> map.put(s.getId(), s));
        return map;
    }

    Map<Integer, LayerGodown> mapGodowns(long tenantId) {
        Map<Integer, LayerGodown> map = new HashMap<>();
        godownRepo.findByTenantIdAndIsDeletedFalseOrderByNameAsc(tenantId).forEach(g -> map.put(g.getId(), g));
        return map;
    }

    Map<Integer, LayerBirdBatch> mapBatches(long tenantId) {
        Map<Integer, LayerBirdBatch> map = new HashMap<>();
        batchRepo.findByTenantIdAndIsDeletedFalseOrderByPlacementDateDescIdDesc(tenantId).forEach(b -> map.put(b.getId(), b));
        return map;
    }

    Map<Integer, LayerItem> mapItems(long tenantId) {
        Map<Integer, LayerItem> map = new HashMap<>();
        itemRepo.findByTenantIdAndIsDeletedFalseOrderByCategoryAscNameAsc(tenantId).forEach(i -> map.put(i.getId(), i));
        return map;
    }

    private ConsumptionView toConsumptionView(
            Integer id, LocalDate logDate, Integer shedId, Integer batchId, Integer itemId,
            BigDecimal qty, String notes,
            Map<Integer, LayerShed> sheds, Map<Integer, LayerBirdBatch> batches, Map<Integer, LayerItem> items
    ) {
        LayerShed shed = sheds.get(shedId);
        LayerBirdBatch batch = batchId != null ? batches.get(batchId) : null;
        LayerItem item = items.get(itemId);
        return new ConsumptionView(
                id,
                logDate,
                shedId,
                shed != null ? shed.getName() : "Shed #" + shedId,
                batchId,
                batch != null ? batch.getBatchCode() : null,
                itemId,
                item != null ? item.getName() : "Item #" + itemId,
                item != null ? item.getUnit() : "",
                qty,
                notes
        );
    }
}
