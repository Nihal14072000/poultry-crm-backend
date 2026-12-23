package com.example.demo.service;

import com.example.demo.entity.FinanceOrderSettlement;
import com.example.demo.entity.FinancePaymentAllocation;
import com.example.demo.entity.Payment;
import com.example.demo.entity.Expenses;
import com.example.demo.entity.Trip;
import com.example.demo.entity.BuyingParty;
import com.example.demo.entity.Order;
import com.example.demo.entity.TripPartyRelation;
import com.example.demo.dto.BuyingPartydto;
import com.example.demo.dto.TripRetrieveResponse;
import com.example.demo.repository.FinanceOrderSettlementRepository;
import com.example.demo.repository.FinancePaymentAllocationRepository;
import com.example.demo.repository.FinanceReceivablesRepository;
import com.example.demo.repository.PaymentRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;

class FinanceServiceTest {
    @Test
    void allocationUsesThePaymentType() {
        var settlements = mock(FinanceOrderSettlementRepository.class);
        var allocations = mock(FinancePaymentAllocationRepository.class);
        var payments = mock(PaymentRepository.class);
        var payment = new Payment();
        payment.setId(1); payment.setPaymentType("BUYER_RECEIPT"); payment.setSellingPartyId(2);
        payment.setAmount(BigDecimal.TEN); payment.setStatus("COMPLETED");
        var settlement = new FinanceOrderSettlement();
        settlement.setId(3); settlement.setSellingPartyId(2); settlement.setBuyerDueAmount(BigDecimal.TEN);
        when(payments.findById(1)).thenReturn(Optional.of(payment));
        when(settlements.findById(3)).thenReturn(Optional.of(settlement));
        when(allocations.sumAllocatedForPayment(any(), org.mockito.ArgumentMatchers.eq(1))).thenReturn(BigDecimal.ZERO);
        when(allocations.sumCompletedForSettlement(any(), org.mockito.ArgumentMatchers.eq(3), org.mockito.ArgumentMatchers.eq("BUYER_RECEIPT"))).thenReturn(BigDecimal.ZERO);
        when(allocations.save(any())).thenAnswer(call -> call.getArgument(0));

        var allocation = new FinancePaymentAllocation();
        allocation.setPaymentId(1); allocation.setSettlementId(3); allocation.setAllocatedAmount(BigDecimal.TEN);
        new FinanceService(settlements, allocations, payments, mock(FinanceReceivablesRepository.class)).allocate(allocation);

        assertEquals("BUYER_RECEIPT", allocation.getAllocationType());
    }

    @Test
    void tripCreationSavesEachInitialPaymentAndExpense() {
        var tripRepository = mock(com.example.demo.repository.TripRepository.class);
        var relations = mock(TripPartyRelationService.class);
        var paymentService = mock(PaymentService.class);
        var expensesService = mock(ExpensesService.class);
        var savedTrip = new Trip(); savedTrip.setTripId(7);
        when(tripRepository.save(any())).thenReturn(savedTrip);
        when(relations.findActiveByTripId(7)).thenReturn(java.util.List.of());
        var payment = new Payment(); payment.setPaymentType("SELLER_PAYOUT"); payment.setBuyingPartyId(2); payment.setAmount(BigDecimal.ONE); payment.setStatus("COMPLETED");
        var expense = new Expenses(); expense.setAmount(BigDecimal.ONE); expense.setExpenseDate(java.time.LocalDate.now()); expense.setCategory("Fuel");
        var request = new TripRetrieveResponse(); request.setPayments(java.util.List.of(payment)); request.setExpenses(java.util.List.of(expense));
        var service = new TripService(tripRepository, mock(com.example.demo.repository.TripSequenceRepository.class), mock(VehicleService.class), mock(DriverService.class), mock(SupervisorService.class), mock(EmployeeService.class), mock(BuyingPartyService.class), mock(SellingPartyService.class), relations, mock(PartyOrderRelationService.class), paymentService, expensesService, mock(TenantConfService.class), mock(OpenTripSyncService.class));

        service.createTrip(request);

        assertEquals(7, payment.getTripId()); assertEquals(7, expense.getTripId());
        verify(paymentService).create(payment); verify(expensesService).create(expense);
    }

    @Test
    void tripCreationAddsPartyOrdersWithoutReplacingExistingRelations() {
        var tripRepository = mock(com.example.demo.repository.TripRepository.class);
        var tripRelations = mock(TripPartyRelationService.class);
        var buyingPartyService = mock(BuyingPartyService.class);
        var partyOrderRelations = mock(PartyOrderRelationService.class);
        var savedTrip = new Trip(); savedTrip.setTripId(7);
        var party = new BuyingParty(); party.setId(2);
        var order = new Order(); order.setId(3);
        var partyRequest = new BuyingPartydto(); partyRequest.setOrder(java.util.List.of(order));
        var request = new TripRetrieveResponse(); request.setBuyingParties(java.util.List.of(partyRequest));
        when(tripRepository.save(any())).thenReturn(savedTrip);
        when(tripRelations.findActiveByTripId(7)).thenReturn(java.util.List.of());
        when(buyingPartyService.create(any())).thenReturn(party);

        var service = new TripService(
                tripRepository,
                mock(com.example.demo.repository.TripSequenceRepository.class),
                mock(VehicleService.class),
                mock(DriverService.class),
                mock(SupervisorService.class),
                mock(EmployeeService.class),
                buyingPartyService,
                mock(SellingPartyService.class),
                tripRelations,
                partyOrderRelations,
                mock(PaymentService.class),
                mock(ExpensesService.class),
                mock(TenantConfService.class),
                mock(OpenTripSyncService.class));

        service.createTrip(request);

        verify(partyOrderRelations).addOrders(2, java.util.List.of(order), "B", 7);
        verify(partyOrderRelations, never()).replaceOrders(2, java.util.List.of(order), "B", 7);
    }

    @Test
    void tripRetrieveScopesOrdersToTheRequestedTrip() {
        var tripRepository = mock(com.example.demo.repository.TripRepository.class);
        var tripRelations = mock(TripPartyRelationService.class);
        var buyingPartyService = mock(BuyingPartyService.class);
        var partyOrderRelations = mock(PartyOrderRelationService.class);
        var trip = new Trip(); trip.setTripId(7);
        var relation = new TripPartyRelation(); relation.setTripId(7); relation.setPartyId(2);
        relation.setPartyType("B");
        var party = new BuyingParty(); party.setId(2);
        when(tripRepository.findById(7)).thenReturn(Optional.of(trip));
        when(tripRelations.findActiveByTripId(7)).thenReturn(java.util.List.of(relation));
        when(buyingPartyService.findById(2)).thenReturn(Optional.of(party));

        var service = new TripService(
                tripRepository,
                mock(com.example.demo.repository.TripSequenceRepository.class),
                mock(VehicleService.class),
                mock(DriverService.class),
                mock(SupervisorService.class),
                mock(EmployeeService.class),
                buyingPartyService,
                mock(SellingPartyService.class),
                tripRelations,
                partyOrderRelations,
                mock(PaymentService.class),
                mock(ExpensesService.class),
                mock(TenantConfService.class),
                mock(OpenTripSyncService.class));

        service.retrieve(7);

        verify(partyOrderRelations).findActiveOrders(7, 2, "B");
    }
}
