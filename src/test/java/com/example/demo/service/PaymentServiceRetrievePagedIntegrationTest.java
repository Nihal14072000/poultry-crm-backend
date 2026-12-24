package com.example.demo.service;

import com.example.demo.dto.PagedResponse;
import com.example.demo.dto.PaymentRetrieveResponse;
import com.example.demo.entity.FinancePaymentAllocation;
import com.example.demo.repository.BuyingPartyRepository;
import com.example.demo.repository.EmployeeRepository;
import com.example.demo.repository.FinancePaymentAllocationRepository;
import com.example.demo.repository.OrderRepository;
import com.example.demo.repository.PartyOrderRelationRepository;
import com.example.demo.repository.PaymentRepository;
import com.example.demo.repository.SellingPartyRepository;
import com.example.demo.repository.TripRepository;
import com.example.demo.repository.VehicleRepository;
import com.example.demo.security.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Statement;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PaymentServiceRetrievePagedIntegrationTest {
    private FinancePaymentAllocationRepository allocationRepository;
    private TripPartyRelationService tripPartyRelationService;
    private PartyOrderRelationService partyOrderRelationService;
    private PaymentService service;

    @BeforeEach
    void setUp() throws Exception {
        TenantContext.setTenantId(1L);
        DriverManagerDataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:payment-paged;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "sa",
                "");
        try (Connection c = ds.getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE SCHEMA IF NOT EXISTS demo");
            s.execute("DROP TABLE IF EXISTS demo.payment");
            s.execute("DROP TABLE IF EXISTS demo.buying_party");
            s.execute("DROP TABLE IF EXISTS demo.selling_party");
            s.execute("DROP TABLE IF EXISTS demo.trip");
            s.execute("DROP TABLE IF EXISTS demo.\"order\"");

            s.execute("CREATE TABLE demo.buying_party (id INT PRIMARY KEY, tenant_id BIGINT, name VARCHAR(150), contact VARCHAR(50), location VARCHAR(255), outstanding INT, isactive BOOLEAN, isdeleted BOOLEAN, createdate TIMESTAMP, updateddate TIMESTAMP, created_by INT, updated_by INT)");
            s.execute("CREATE TABLE demo.selling_party (id INT PRIMARY KEY, tenant_id BIGINT, name VARCHAR(150), contact VARCHAR(50), location VARCHAR(255), outstanding INT, isactive BOOLEAN, isdeleted BOOLEAN, createdate TIMESTAMP, updateddate TIMESTAMP, created_by INT, updated_by INT)");
            s.execute("CREATE TABLE demo.trip (trip_id INT PRIMARY KEY, tenant_id BIGINT, trip_number VARCHAR(50), route VARCHAR(255), \"date\" DATE, pickup_id INT, drop_id INT, status VARCHAR(50), createdate TIMESTAMP, updateddate TIMESTAMP, created_by INT, updated_by INT)");
            s.execute("CREATE TABLE demo.\"order\" (id INT PRIMARY KEY, tenant_id BIGINT, trip_id INT, order_type_id INT, qty INT, weight NUMERIC(10,2), rate NUMERIC(10,2), total NUMERIC(12,2), isactive BOOLEAN, isdeleted BOOLEAN, createdate TIMESTAMP, updateddate TIMESTAMP, created_by INT, updated_by INT)");
            s.execute("CREATE TABLE demo.payment (id INT PRIMARY KEY, tenant_id BIGINT, buying_party_id INT, selling_party_id INT, actual_order_id INT, trip_id INT, note VARCHAR(500), isactive BOOLEAN, isdeleted BOOLEAN, create_date TIMESTAMP, updated_date TIMESTAMP, created_by INT, updated_by INT, payment_type VARCHAR(20), amount NUMERIC(14,2), payment_date DATE, payment_method VARCHAR(30), external_reference VARCHAR(100), bill_number VARCHAR(100), status VARCHAR(20))");

            s.execute("INSERT INTO demo.buying_party VALUES (10, 1, 'Prime Farm', '999', 'Pune', 0, true, false, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 1, 1)");
            s.execute("INSERT INTO demo.selling_party VALUES (20, 1, 'City Poultry', '888', 'Miraj', 500, true, false, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 1, 1)");
            s.execute("INSERT INTO demo.trip VALUES (100, 1, 'TR-0100', 'Sangli', DATE '2026-12-20', 1, 2, 'Completed', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 1, 1)");
            s.execute("INSERT INTO demo.\"order\" VALUES (30, 1, 100, 1, 50, 100.00, 110.00, 11000.00, true, false, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 1, 1)");
            s.execute("INSERT INTO demo.payment VALUES " +
                    "(1, 1, NULL, 20, 30, 100, 'Receipt 1', true, false, TIMESTAMP '2026-12-20 10:00:00', NULL, 1, NULL, 'BUYER_RECEIPT', 5000.00, DATE '2026-12-20', 'UPI', 'UTR-1', 'B-1', 'COMPLETED')," +
                    "(2, 1, 10, NULL, NULL, 100, 'Payout 2', true, false, TIMESTAMP '2026-12-22 12:00:00', NULL, 1, NULL, 'SELLER_PAYOUT', 8000.00, DATE '2026-12-22', 'CASH', 'REF-2', NULL, 'COMPLETED')");
        }

        allocationRepository = mock(FinancePaymentAllocationRepository.class);
        tripPartyRelationService = mock(TripPartyRelationService.class);
        partyOrderRelationService = mock(PartyOrderRelationService.class);

        FinancePaymentAllocation alloc = new FinancePaymentAllocation();
        alloc.setId(501);
        alloc.setTenantId(1L);
        alloc.setPaymentId(2);
        alloc.setAllocatedAmount(new BigDecimal("8000.00"));
        FinancePaymentAllocation otherTenantAlloc = new FinancePaymentAllocation();
        otherTenantAlloc.setId(502);
        otherTenantAlloc.setTenantId(2L);
        otherTenantAlloc.setPaymentId(2);
        when(allocationRepository.findByPaymentIdIn(List.of(2)))
                .thenReturn(List.of(alloc, otherTenantAlloc));
        when(allocationRepository.findByPaymentIdIn(List.of(2, 1)))
                .thenReturn(List.of(alloc, otherTenantAlloc));

        service = new PaymentService(
                mock(PaymentRepository.class),
                mock(PartyOrderRelationRepository.class),
                mock(BuyingPartyRepository.class),
                mock(OrderRepository.class),
                mock(TripRepository.class),
                mock(SellingPartyRepository.class),
                allocationRepository,
                mock(VehicleRepository.class),
                mock(EmployeeRepository.class),
                tripPartyRelationService,
                partyOrderRelationService,
                JdbcClient.create(ds)
        );
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void loadsPagedPaymentsWithLeftJoinsAndBatchAllocationsWithoutNPlusOne() {
        PagedResponse<PaymentRetrieveResponse> page0 = service.retrievePaged(0, 1, null, null, null, null, null);
        assertEquals(2L, page0.totalElements());
        assertEquals(2, page0.totalPages());
        assertEquals(1, page0.items().size());

        PaymentRetrieveResponse row = page0.items().get(0);
        assertEquals(2, row.getId());
        assertNotNull(row.getBuyingParty());
        assertEquals("Prime Farm", row.getBuyingParty().getName());
        assertNotNull(row.getTrip());
        assertEquals("TR-0100", row.getTrip().getTripNumber());
        assertEquals(1, row.getAllocations().size());
        assertEquals(501, row.getAllocations().get(0).getId());

        verify(allocationRepository).findByPaymentIdIn(List.of(2));
        verifyNoInteractions(tripPartyRelationService, partyOrderRelationService);
    }

    @Test
    void supportsSearchingByPartyNameAndTripNumber() {
        PagedResponse<PaymentRetrieveResponse> byParty = service.retrievePaged(0, 10, null, null, null, null, "City Poultry");
        assertEquals(1L, byParty.totalElements());
        assertEquals(1, byParty.items().get(0).getId());
        assertEquals("City Poultry", byParty.items().get(0).getSellingParty().getName());

        PagedResponse<PaymentRetrieveResponse> byTrip = service.retrievePaged(0, 10, null, null, null, null, "TR-0100");
        assertEquals(2L, byTrip.totalElements());
    }

    @Test
    void filtersByPartyIdAndPartyTypWithoutCrossPartyCollision() {
        PagedResponse<PaymentRetrieveResponse> buying = service.retrievePaged(0, 10, null, null, null, 10, "B", null);
        assertEquals(1L, buying.totalElements());
        assertEquals(2, buying.items().get(0).getId());

        PagedResponse<PaymentRetrieveResponse> wrongRoleForBuyingId = service.retrievePaged(0, 10, null, null, null, 10, "S", null);
        assertEquals(0L, wrongRoleForBuyingId.totalElements());

        PagedResponse<PaymentRetrieveResponse> selling = service.retrievePaged(0, 10, null, null, null, 20, "S", null);
        assertEquals(1L, selling.totalElements());
        assertEquals(1, selling.items().get(0).getId());
    }
}
