package com.example.demo.controller;

import com.example.demo.entity.Order;
import com.example.demo.entity.Trip;
import com.example.demo.repository.TripRepository;
import com.example.demo.service.PartyOrderRelationService;
import com.example.demo.service.OrderService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/orders")
public class OrderController {
    private final OrderService service;
    private final PartyOrderRelationService partyOrderRelationService;
    private final TripRepository tripRepository;

    public OrderController(OrderService service, PartyOrderRelationService partyOrderRelationService, TripRepository tripRepository) {
        this.service = service;
        this.partyOrderRelationService = partyOrderRelationService;
        this.tripRepository = tripRepository;
    }

    @GetMapping
    public ResponseEntity<List<Order>> findAll(
            @RequestParam(required = false) Integer partyId,
            @RequestParam(required = false) String partyType,
            @RequestParam(required = false) LocalDate startDate,
            @RequestParam(required = false) LocalDate endDate
    ) {
        if (startDate != null && endDate != null && startDate.isAfter(endDate)) {
            return ResponseEntity.badRequest().build();
        }
        if (partyId == null && partyType == null) {
            return ResponseEntity.ok(withTripNumbers(service.findAll(startDate, endDate)));
        }
        String resolvedType = resolveActualPartyType(partyType);
        if (partyId == null || partyId <= 0 || resolvedType == null) {
            return ResponseEntity.badRequest().build();
        }
        if (startDate == null && endDate == null) {
            return ResponseEntity.ok(withTripNumbers(partyOrderRelationService.findActiveOrders(partyId, resolvedType)));
        }
        return ResponseEntity.ok(withTripNumbers(service.findActiveByPartyIdAndPartyType(
                partyId, resolvedType, startDate, endDate
        )));
    }

    private List<Order> withTripNumbers(List<Order> orders) {
        if (orders == null || orders.isEmpty()) return orders;
        Set<Integer> tripIds = orders.stream()
                .map(Order::getTripId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (tripIds.isEmpty()) return orders;
        Map<Integer, String> tripNumbers = tripRepository.findAllById(tripIds).stream()
                .collect(Collectors.toMap(Trip::getTripId, t -> t.getTripNumber() != null ? t.getTripNumber() : ("TR-" + t.getTripId()), (a, b) -> a));
        for (Order order : orders) {
            if (order.getTripId() != null) {
                order.setTripNumber(tripNumbers.get(order.getTripId()));
            }
        }
        return orders;
    }

    @GetMapping("/total")
    public ResponseEntity<BigDecimal> getPartyOrderTotal(
            @RequestParam Integer partyId,
            @RequestParam String partyType,
            @RequestParam(required = false) Integer tripId
    ) {
        String resolvedType = resolveActualPartyType(partyType);
        if (partyId == null || partyId <= 0 || resolvedType == null
                || (tripId != null && tripId <= 0)) {
            return ResponseEntity.badRequest().build();
        }
        BigDecimal total = tripId == null
                ? service.sumActiveOrderWeightTimesRateByPartyIdAndPartyType(partyId, resolvedType)
                : service.sumActiveOrderWeightTimesRateByTripIdAndPartyIdAndPartyType(
                        tripId, partyId, resolvedType);
        return ResponseEntity.ok(total.setScale(0, RoundingMode.HALF_UP));
    }

    private String resolveActualPartyType(String partyType) {
        if (PartyOrderRelationService.BUYING_PARTY_TYPE.equals(partyType)
                || PartyOrderRelationService.SUPPLIER_PICKUP_PARTY_TYPE.equals(partyType)) {
            return PartyOrderRelationService.SUPPLIER_PICKUP_PARTY_TYPE;
        }
        if (PartyOrderRelationService.SELLING_PARTY_TYPE.equals(partyType)
                || PartyOrderRelationService.VENDOR_DELIVERY_PARTY_TYPE.equals(partyType)) {
            return PartyOrderRelationService.VENDOR_DELIVERY_PARTY_TYPE;
        }
        return null;
    }

    @GetMapping("/{id}")
    public ResponseEntity<Order> findById(@PathVariable Integer id) {
        return service.findById(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping
    public ResponseEntity<Order> create(@RequestBody Order order) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(order));
    }

    @PutMapping("/{id}")
    public ResponseEntity<Order> update(@PathVariable Integer id, @RequestBody Order order) {
        return service.update(id, order)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Integer id) {
        if (!service.delete(id)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.noContent().build();
    }
}
