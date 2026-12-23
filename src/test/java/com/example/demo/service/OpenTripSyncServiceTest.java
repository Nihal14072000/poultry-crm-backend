package com.example.demo.service;

import com.example.demo.dto.BuyingPartydto;
import com.example.demo.dto.SellingPartydto;
import com.example.demo.dto.TripRetrieveResponse;
import com.example.demo.entity.Delivery;
import com.example.demo.entity.Order;
import com.example.demo.entity.SupplierPickup;
import com.example.demo.entity.VendorDelivery;
import com.example.demo.repository.DeliveryRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OpenTripSyncServiceTest {
    @Test
    @SuppressWarnings("unchecked")
    void syncFromPlannedTripCopiesOrdersIntoFreshActualPickupsAndDeliveries() {
        var supplierPickupService = mock(SupplierPickupService.class);
        var vendorDeliveryService = mock(VendorDeliveryService.class);
        var partyOrderRelationService = mock(PartyOrderRelationService.class);
        var deliveryRepository = mock(DeliveryRepository.class);
        var syncService = new OpenTripSyncService(
                supplierPickupService, vendorDeliveryService, partyOrderRelationService, deliveryRepository);

        Order plannedPurchase = new Order();
        plannedPurchase.setId(101);
        plannedPurchase.setOrderTypeId(1);
        plannedPurchase.setQty(120);
        plannedPurchase.setWeight(new BigDecimal("240.00"));
        plannedPurchase.setRate(new BigDecimal("110.00"));
        plannedPurchase.setTotal(new BigDecimal("26400.00"));

        Order plannedSale = new Order();
        plannedSale.setId(102);
        plannedSale.setOrderTypeId(1);
        plannedSale.setQty(120);
        plannedSale.setWeight(new BigDecimal("240.00"));
        plannedSale.setRate(new BigDecimal("125.00"));
        plannedSale.setTotal(new BigDecimal("30000.00"));

        BuyingPartydto buyer = new BuyingPartydto();
        buyer.setId(11);
        buyer.setOrder(List.of(plannedPurchase));

        SellingPartydto seller = new SellingPartydto();
        seller.setId(22);
        seller.setOrder(List.of(plannedSale));

        TripRetrieveResponse request = new TripRetrieveResponse();
        request.setBuyingParties(List.of(buyer));
        request.setSellingParties(List.of(seller));

        SupplierPickup savedPickup = new SupplierPickup();
        savedPickup.setId(301);
        savedPickup.setBuyingPartyId(11);
        VendorDelivery savedVendorDelivery = new VendorDelivery();
        savedVendorDelivery.setId(401);
        savedVendorDelivery.setSellingPartyId(22);
        savedVendorDelivery.setBillNumber("BILL-99");

        Delivery existingVendorLink = new Delivery();
        existingVendorLink.setId(501);
        existingVendorLink.setTripId(77);
        existingVendorLink.setVendorDelieveryId(401);
        existingVendorLink.setTenantId(1L);
        existingVendorLink.setIsActive(true);
        existingVendorLink.setIsDeleted(false);

        Order actualPickupOrder = new Order();
        actualPickupOrder.setId(901);
        Order actualDeliveryOrder = new Order();
        actualDeliveryOrder.setId(902);

        when(deliveryRepository.findByTripId(77)).thenReturn(List.of(existingVendorLink));
        when(supplierPickupService.create(any())).thenReturn(savedPickup);
        when(vendorDeliveryService.findById(401)).thenReturn(Optional.of(savedVendorDelivery));
        when(partyOrderRelationService.findActiveOrders(77, 11, PartyOrderRelationService.SUPPLIER_PICKUP_PARTY_TYPE))
                .thenReturn(List.of(actualPickupOrder));
        when(partyOrderRelationService.findActiveOrders(77, 22, PartyOrderRelationService.VENDOR_DELIVERY_PARTY_TYPE))
                .thenReturn(List.of(actualDeliveryOrder));

        syncService.syncFromPlannedTrip(77, request, 1L);

        ArgumentCaptor<List<Order>> pickupOrdersCaptor = ArgumentCaptor.forClass(List.class);
        verify(partyOrderRelationService).replaceOrders(
                eq(11), pickupOrdersCaptor.capture(), eq(PartyOrderRelationService.SUPPLIER_PICKUP_PARTY_TYPE), eq(77));
        assertNull(pickupOrdersCaptor.getValue().get(0).getId());
        assertEquals(77, pickupOrdersCaptor.getValue().get(0).getTripId());
        assertEquals(new BigDecimal("26400.00"), pickupOrdersCaptor.getValue().get(0).getTotal());
        assertEquals(901, savedPickup.getActualOrderId());
        verify(supplierPickupService).update(301, savedPickup);

        verify(vendorDeliveryService).update(401, savedVendorDelivery);
        assertEquals("BILL-99", savedVendorDelivery.getBillNumber());
        assertEquals(902, savedVendorDelivery.getActualOrderId());
        verify(deliveryRepository).save(any(Delivery.class));
    }
}
