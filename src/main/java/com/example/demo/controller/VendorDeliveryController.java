package com.example.demo.controller;

import com.example.demo.dto.VendorDeliveryWriteRequest;
import com.example.demo.entity.Order;
import com.example.demo.entity.VendorDelivery;
import com.example.demo.service.OrderService;
import com.example.demo.service.PartyOrderRelationService;
import com.example.demo.service.VendorDeliveryService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/vendor-deliveries")
public class VendorDeliveryController {
    private final VendorDeliveryService service;
    private final PartyOrderRelationService partyOrderRelationService;
    private final OrderService orderService;

    public VendorDeliveryController(
            VendorDeliveryService service,
            PartyOrderRelationService partyOrderRelationService,
            OrderService orderService
    ) {
        this.service = service;
        this.partyOrderRelationService = partyOrderRelationService;
        this.orderService = orderService;
    }

    @GetMapping
    public List<VendorDelivery> findAll() {
        return service.findAll();
    }

    @GetMapping("/{id}")
    public ResponseEntity<VendorDelivery> findById(@PathVariable Integer id) {
        return service.findById(id).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping
    public ResponseEntity<VendorDelivery> create(@RequestBody VendorDeliveryWriteRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(toEntity(request)));
    }

    @PutMapping("/{id}")
    public ResponseEntity<VendorDelivery> update(
            @PathVariable Integer id,
            @RequestBody VendorDeliveryWriteRequest request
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
        VendorDelivery delivery = service.findById(id).orElse(null);
        if (delivery == null) {
            return ResponseEntity.notFound().build();
        }
        if (delivery.getSellingPartyId() == null) {
            return ResponseEntity.badRequest().build();
        }
        Order tripAnchor = findTripAnchorOrder(delivery);
        if (tripAnchor == null) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.ok(partyOrderRelationService.findActiveOrders(
                tripAnchor.getTripId(), delivery.getSellingPartyId(),
                PartyOrderRelationService.VENDOR_DELIVERY_PARTY_TYPE));
    }

    @PutMapping("/{id}/orders")
    public ResponseEntity<List<Order>> replaceOrders(
            @PathVariable Integer id,
            @RequestBody List<Order> orders
    ) {
        VendorDelivery delivery = service.findById(id).orElse(null);
        if (delivery == null) {
            return ResponseEntity.notFound().build();
        }
        if (delivery.getSellingPartyId() == null) {
            return ResponseEntity.badRequest().build();
        }
        Order tripAnchor = findTripAnchorOrder(delivery);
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
                delivery.getSellingPartyId(), orders,
                PartyOrderRelationService.VENDOR_DELIVERY_PARTY_TYPE, tripId);
        List<Order> savedOrders = partyOrderRelationService.findActiveOrders(
                tripId, delivery.getSellingPartyId(),
                PartyOrderRelationService.VENDOR_DELIVERY_PARTY_TYPE);
        if (delivery.getActualOrderId() == null && !savedOrders.isEmpty()) {
            delivery.setActualOrderId(savedOrders.get(0).getId());
            service.update(id, delivery);
        }
        return ResponseEntity.ok(savedOrders);
    }

    private Order findTripAnchorOrder(VendorDelivery delivery) {
        if (delivery.getActualOrderId() == null) {
            return null;
        }
        Order actualOrder = orderService.findById(delivery.getActualOrderId()).orElse(null);
        return actualOrder != null && actualOrder.getTripId() != null ? actualOrder : null;
    }

    private VendorDelivery toEntity(VendorDeliveryWriteRequest request) {
        VendorDelivery delivery = new VendorDelivery();
        delivery.setSellingPartyId(request.getSellingPartyId());
        delivery.setActualOrderId(request.getActualOrderId());
        delivery.setNote(request.getNote());
        delivery.setBillNumber(request.getBillNumber());
        return delivery;
    }
}
