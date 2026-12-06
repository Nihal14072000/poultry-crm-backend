package com.example.demo.controller;

import com.example.demo.dto.SupplierPickupRetrieveResponse;
import com.example.demo.dto.SupplierPickupWriteRequest;
import com.example.demo.entity.Order;
import com.example.demo.entity.SupplierPickup;
import com.example.demo.service.OrderService;
import com.example.demo.service.PartyOrderRelationService;
import com.example.demo.service.SupplierPickupService;
import io.swagger.v3.oas.annotations.Operation;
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

import java.util.List;

@RestController
@RequestMapping("/api/supplier-pickups")
public class SupplierPickupController {
    private final SupplierPickupService service;
    private final PartyOrderRelationService partyOrderRelationService;
    private final OrderService orderService;

    public SupplierPickupController(
            SupplierPickupService service,
            PartyOrderRelationService partyOrderRelationService,
            OrderService orderService
    ) {
        this.service = service;
        this.partyOrderRelationService = partyOrderRelationService;
        this.orderService = orderService;
    }

    @GetMapping
    public List<SupplierPickup> findAll() {
        return service.findAll();
    }

    @GetMapping("/{id}")
    public ResponseEntity<SupplierPickup> findById(@PathVariable Integer id) {
        return service.findById(id).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/{id}/retrieve")
    @Operation(
            summary = "Retrieve supplier pickup details",
            description = "Returns the supplier pickup with its buying party and all actual orders associated with that party for the trip. Returns 404 if it does not exist."
    )
    public ResponseEntity<SupplierPickupRetrieveResponse> retrieve(
            @PathVariable Integer id,
            @RequestParam(required = false) Integer tripId
    ) {
        return service.retrieve(id, tripId).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping
    public ResponseEntity<SupplierPickupRetrieveResponse> create(@RequestBody SupplierPickupWriteRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.createAndRetrieve(toEntity(request)));
    }

    @PutMapping("/{id}")
    public ResponseEntity<SupplierPickup> update(
            @PathVariable Integer id,
            @RequestBody SupplierPickupWriteRequest request
    ) {
        return service.update(id, toEntity(request)).map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Integer id) {
        return service.delete(id) ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    @GetMapping("/{id}/orders")
    public ResponseEntity<List<Order>> findOrders(@PathVariable Integer id) {
        SupplierPickup pickup = service.findById(id).orElse(null);
        if (pickup == null) {
            return ResponseEntity.notFound().build();
        }
        if (pickup.getBuyingPartyId() == null) {
            return ResponseEntity.badRequest().build();
        }
        Order tripAnchor = findTripAnchorOrder(pickup);
        if (tripAnchor == null) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.ok(partyOrderRelationService.findActiveOrders(
                tripAnchor.getTripId(), pickup.getBuyingPartyId(),
                PartyOrderRelationService.SUPPLIER_PICKUP_PARTY_TYPE));
    }

    @PutMapping("/{id}/orders")
    public ResponseEntity<List<Order>> replaceOrders(
            @PathVariable Integer id,
            @RequestBody List<Order> orders
    ) {
        SupplierPickup pickup = service.findById(id).orElse(null);
        if (pickup == null) {
            return ResponseEntity.notFound().build();
        }
        if (pickup.getBuyingPartyId() == null) {
            return ResponseEntity.badRequest().build();
        }
        Order tripAnchor = findTripAnchorOrder(pickup);
        Integer tripId = tripAnchor != null
                ? tripAnchor.getTripId()
                : (orders == null ? null : orders.stream()
                        .map(Order::getTripId)
                        .filter(java.util.Objects::nonNull)
                        .findFirst()
                        .orElse(null));
        if (tripId == null) {
            return ResponseEntity.badRequest().build();
        }
        partyOrderRelationService.replaceOrders(
                pickup.getBuyingPartyId(), orders,
                PartyOrderRelationService.SUPPLIER_PICKUP_PARTY_TYPE, tripId);
        List<Order> savedOrders = partyOrderRelationService.findActiveOrders(
                tripId, pickup.getBuyingPartyId(),
                PartyOrderRelationService.SUPPLIER_PICKUP_PARTY_TYPE);
        if (pickup.getActualOrderId() == null && !savedOrders.isEmpty()) {
            pickup.setActualOrderId(savedOrders.get(0).getId());
            service.update(id, pickup);
        }
        return ResponseEntity.ok(savedOrders);
    }

    private Order findTripAnchorOrder(SupplierPickup pickup) {
        if (pickup.getActualOrderId() == null) {
            return null;
        }
        Order actualOrder = orderService.findById(pickup.getActualOrderId()).orElse(null);
        return actualOrder != null && actualOrder.getTripId() != null ? actualOrder : null;
    }

    private SupplierPickup toEntity(SupplierPickupWriteRequest request) {
        SupplierPickup pickup = new SupplierPickup();
        pickup.setBuyingPartyId(request.getBuyingPartyId());
        pickup.setActualOrderId(request.getActualOrderId());
        pickup.setNote(request.getNote());
        return pickup;
    }
}
