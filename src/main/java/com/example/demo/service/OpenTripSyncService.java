package com.example.demo.service;

import com.example.demo.dto.BuyingPartydto;
import com.example.demo.dto.SellingPartydto;
import com.example.demo.dto.TripRetrieveResponse;
import com.example.demo.entity.ActiveRecord;
import com.example.demo.entity.Delivery;
import com.example.demo.entity.Order;
import com.example.demo.entity.SupplierPickup;
import com.example.demo.entity.VendorDelivery;
import com.example.demo.repository.DeliveryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
public class OpenTripSyncService {
    private static final int ACTIVE_DELIVERY_STATUS = 1;

    private final SupplierPickupService supplierPickupService;
    private final VendorDeliveryService vendorDeliveryService;
    private final PartyOrderRelationService partyOrderRelationService;
    private final DeliveryRepository deliveryRepository;

    public OpenTripSyncService(
            SupplierPickupService supplierPickupService,
            VendorDeliveryService vendorDeliveryService,
            PartyOrderRelationService partyOrderRelationService,
            DeliveryRepository deliveryRepository
    ) {
        this.supplierPickupService = supplierPickupService;
        this.vendorDeliveryService = vendorDeliveryService;
        this.partyOrderRelationService = partyOrderRelationService;
        this.deliveryRepository = deliveryRepository;
    }

    @Transactional
    public void syncFromPlannedTrip(Integer tripId, TripRetrieveResponse request, long tenantId) {
        if (tripId == null || request == null) {
            return;
        }
        List<Delivery> activeLinks = deliveryRepository.findByTripId(tripId).stream()
                .filter(ActiveRecord::isActiveRecord)
                .filter(d -> Objects.equals(d.getTenantId(), tenantId))
                .toList();

        if (request.getBuyingParties() != null) {
            syncSupplierPickups(tripId, tenantId, activeLinks, request.getBuyingParties());
        }
        if (request.getSellingParties() != null) {
            syncVendorDeliveries(tripId, tenantId, activeLinks, request.getSellingParties());
        }
    }

    private void syncSupplierPickups(
            Integer tripId,
            long tenantId,
            List<Delivery> activeLinks,
            List<BuyingPartydto> buyingParties
    ) {
        Map<Integer, Delivery> deliveryByPickupId = new HashMap<>();
        Map<Integer, SupplierPickup> existingByPartyId = new HashMap<>();
        for (Delivery link : activeLinks) {
            if (link.getSupplierPickupId() == null) {
                continue;
            }
            deliveryByPickupId.put(link.getSupplierPickupId(), link);
            supplierPickupService.findById(link.getSupplierPickupId()).ifPresent(pickup -> {
                if (pickup.getBuyingPartyId() != null) {
                    existingByPartyId.putIfAbsent(pickup.getBuyingPartyId(), pickup);
                }
            });
        }

        Set<Integer> retainedPartyIds = new HashSet<>();
        for (BuyingPartydto partyRequest : buyingParties) {
            Integer partyId = partyRequest.getId();
            if (partyId == null) {
                continue;
            }
            retainedPartyIds.add(partyId);
            SupplierPickup pickup = existingByPartyId.get(partyId);
            if (pickup == null) {
                pickup = new SupplierPickup();
                pickup.setBuyingPartyId(partyId);
                pickup.setIsActive(true);
                pickup.setIsDeleted(false);
                pickup = supplierPickupService.create(pickup);
                createDeliveryLink(tripId, tenantId, pickup.getId(), null);
            }

            List<Order> copies = copyNonZeroOrders(partyRequest.getOrder(), tripId);
            partyOrderRelationService.replaceOrders(
                    partyId, copies, PartyOrderRelationService.SUPPLIER_PICKUP_PARTY_TYPE, tripId);
            List<Order> savedOrders = partyOrderRelationService.findActiveOrders(
                    tripId, partyId, PartyOrderRelationService.SUPPLIER_PICKUP_PARTY_TYPE);
            pickup.setActualOrderId(savedOrders.isEmpty() ? null : savedOrders.get(0).getId());
            supplierPickupService.update(pickup.getId(), pickup);
        }

        for (Map.Entry<Integer, SupplierPickup> entry : existingByPartyId.entrySet()) {
            if (retainedPartyIds.contains(entry.getKey())) {
                continue;
            }
            partyOrderRelationService.replaceOrders(
                    entry.getKey(), List.of(), PartyOrderRelationService.SUPPLIER_PICKUP_PARTY_TYPE, tripId);
            SupplierPickup removed = entry.getValue();
            Delivery link = deliveryByPickupId.get(removed.getId());
            if (link != null) {
                deactivateDeliveryLink(link);
            }
            supplierPickupService.delete(removed.getId());
        }
    }

    private void syncVendorDeliveries(
            Integer tripId,
            long tenantId,
            List<Delivery> activeLinks,
            List<SellingPartydto> sellingParties
    ) {
        Map<Integer, Delivery> deliveryByVendorId = new HashMap<>();
        Map<Integer, VendorDelivery> existingByPartyId = new HashMap<>();
        for (Delivery link : activeLinks) {
            if (link.getVendorDelieveryId() == null) {
                continue;
            }
            deliveryByVendorId.put(link.getVendorDelieveryId(), link);
            vendorDeliveryService.findById(link.getVendorDelieveryId()).ifPresent(vd -> {
                if (vd.getSellingPartyId() != null) {
                    existingByPartyId.putIfAbsent(vd.getSellingPartyId(), vd);
                }
            });
        }

        Set<Integer> retainedPartyIds = new HashSet<>();
        for (SellingPartydto partyRequest : sellingParties) {
            Integer partyId = partyRequest.getId();
            if (partyId == null) {
                continue;
            }
            retainedPartyIds.add(partyId);
            VendorDelivery vendorDelivery = existingByPartyId.get(partyId);
            if (vendorDelivery == null) {
                vendorDelivery = new VendorDelivery();
                vendorDelivery.setSellingPartyId(partyId);
                vendorDelivery.setIsActive(true);
                vendorDelivery.setIsDeleted(false);
                vendorDelivery = vendorDeliveryService.create(vendorDelivery);
                createDeliveryLink(tripId, tenantId, null, vendorDelivery.getId());
            }

            List<Order> copies = copyNonZeroOrders(partyRequest.getOrder(), tripId);
            partyOrderRelationService.replaceOrders(
                    partyId, copies, PartyOrderRelationService.VENDOR_DELIVERY_PARTY_TYPE, tripId);
            List<Order> savedOrders = partyOrderRelationService.findActiveOrders(
                    tripId, partyId, PartyOrderRelationService.VENDOR_DELIVERY_PARTY_TYPE);
            vendorDelivery.setActualOrderId(savedOrders.isEmpty() ? null : savedOrders.get(0).getId());
            vendorDeliveryService.update(vendorDelivery.getId(), vendorDelivery);
        }

        for (Map.Entry<Integer, VendorDelivery> entry : existingByPartyId.entrySet()) {
            if (retainedPartyIds.contains(entry.getKey())) {
                continue;
            }
            partyOrderRelationService.replaceOrders(
                    entry.getKey(), List.of(), PartyOrderRelationService.VENDOR_DELIVERY_PARTY_TYPE, tripId);
            VendorDelivery removed = entry.getValue();
            Delivery link = deliveryByVendorId.get(removed.getId());
            if (link != null) {
                deactivateDeliveryLink(link);
            }
            vendorDeliveryService.delete(removed.getId());
        }
    }

    private void createDeliveryLink(Integer tripId, long tenantId, Integer supplierPickupId, Integer vendorDeliveryId) {
        Delivery link = new Delivery();
        link.setTripId(tripId);
        link.setSupplierPickupId(supplierPickupId);
        link.setVendorDelieveryId(vendorDeliveryId);
        link.setStatus(ACTIVE_DELIVERY_STATUS);
        link.setTenantId(tenantId);
        AuditSupport.markCreated(link);
        deliveryRepository.save(link);
    }

    private void deactivateDeliveryLink(Delivery link) {
        link.setIsActive(false);
        link.setIsDeleted(true);
        AuditSupport.markUpdated(link, link);
        deliveryRepository.save(link);
    }

    private List<Order> copyNonZeroOrders(List<Order> source, Integer tripId) {
        if (source == null || source.isEmpty()) {
            return List.of();
        }
        return source.stream()
                .filter(order -> order != null && (hasPositiveQty(order) || hasPositiveWeight(order)))
                .map(order -> {
                    Order copy = new Order();
                    copy.setTripId(tripId);
                    copy.setOrderTypeId(order.getOrderTypeId());
                    copy.setQty(order.getQty());
                    copy.setWeight(order.getWeight());
                    copy.setRate(order.getRate());
                    copy.setTotal(resolveTotal(order));
                    return copy;
                })
                .toList();
    }

    private boolean hasPositiveQty(Order order) {
        return order.getQty() != null && order.getQty() > 0;
    }

    private boolean hasPositiveWeight(Order order) {
        return order.getWeight() != null && order.getWeight().signum() > 0;
    }

    private BigDecimal resolveTotal(Order order) {
        if (order.getTotal() != null) {
            return order.getTotal();
        }
        if (order.getWeight() != null && order.getRate() != null) {
            return order.getWeight().multiply(order.getRate()).setScale(2, RoundingMode.HALF_UP);
        }
        return BigDecimal.ZERO;
    }
}
