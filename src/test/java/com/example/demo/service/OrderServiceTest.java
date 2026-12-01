package com.example.demo.service;

import com.example.demo.entity.Order;
import com.example.demo.repository.OrderRepository;
import com.example.demo.repository.PartyOrderRelationRepository;
import com.example.demo.security.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrderServiceTest {
    private OrderRepository orderRepository;
    private PartyOrderRelationRepository partyOrderRelationRepository;
    private OrderService service;

    @BeforeEach
    void setUp() {
        TenantContext.setTenantId(1L);
        orderRepository = mock(OrderRepository.class);
        partyOrderRelationRepository = mock(PartyOrderRelationRepository.class);
        service = new OrderService(orderRepository, partyOrderRelationRepository);
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void deleteRemovesPartyOrderRelationsBeforeOrder() {
        Order order = new Order();
        order.setTenantId(1L);
        when(orderRepository.findById(7)).thenReturn(Optional.of(order));

        assertTrue(service.delete(7));

        InOrder deletionOrder = inOrder(partyOrderRelationRepository, orderRepository);
        deletionOrder.verify(partyOrderRelationRepository).deleteByOrderIdAndTenantId(7, 1L);
        deletionOrder.verify(orderRepository).deleteById(7);
    }

    @Test
    void deleteDoesNotRemoveRelationsForMissingOrOtherTenantOrder() {
        Order order = new Order();
        order.setTenantId(2L);
        when(orderRepository.findById(7)).thenReturn(Optional.of(order));

        assertFalse(service.delete(7));

        verify(partyOrderRelationRepository, never()).deleteByOrderIdAndTenantId(7, 1L);
        verify(orderRepository, never()).deleteById(7);
    }

    @Test
    void deleteByTripRemovesRelationsBeforeTenantOrders() {
        service.deleteByTripId(12);

        InOrder deletionOrder = inOrder(partyOrderRelationRepository, orderRepository);
        deletionOrder.verify(partyOrderRelationRepository).deleteByTripIdAndTenantId(12, 1L);
        deletionOrder.verify(orderRepository).deleteByTripIdAndTenantId(12, 1L);
    }
}
