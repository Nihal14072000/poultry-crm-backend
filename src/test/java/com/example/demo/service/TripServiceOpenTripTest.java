package com.example.demo.service;

import com.example.demo.dto.BuyingPartydto;
import com.example.demo.dto.SellingPartydto;
import com.example.demo.dto.TripRetrieveResponse;
import com.example.demo.entity.BuyingParty;
import com.example.demo.entity.Order;
import com.example.demo.entity.Route;
import com.example.demo.entity.SellingParty;
import com.example.demo.entity.Trip;
import com.example.demo.entity.TripSequence;
import com.example.demo.repository.RouteRepository;
import com.example.demo.repository.TripRepository;
import com.example.demo.repository.TripSequenceRepository;
import com.example.demo.security.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TripServiceOpenTripTest {
    private TripRepository tripRepository;
    private TripSequenceRepository tripSequenceRepository;
    private BuyingPartyService buyingPartyService;
    private SellingPartyService sellingPartyService;
    private TripPartyRelationService tripRelations;
    private PartyOrderRelationService partyOrderRelations;
    private TenantConfService tenantConfService;
    private OpenTripSyncService openTripSyncService;
    private RouteRepository routeRepository;
    private TripService service;

    @BeforeEach
    void setUp() {
        TenantContext.setTenantId(1L);
        tripRepository = mock(TripRepository.class);
        tripSequenceRepository = mock(TripSequenceRepository.class);
        buyingPartyService = mock(BuyingPartyService.class);
        sellingPartyService = mock(SellingPartyService.class);
        tripRelations = mock(TripPartyRelationService.class);
        partyOrderRelations = mock(PartyOrderRelationService.class);
        tenantConfService = mock(TenantConfService.class);
        openTripSyncService = mock(OpenTripSyncService.class);
        routeRepository = mock(RouteRepository.class);
        TripSequence seq = new TripSequence();
        seq.setTenantId(1L);
        seq.setStartValue(1L);
        seq.setCurrentValue(0L);
        when(tripSequenceRepository.findByTenantIdForUpdate(1L)).thenReturn(Optional.of(seq));
        when(tripRepository.save(any())).thenAnswer(invocation -> {
            Trip t = invocation.getArgument(0);
            if (t.getTripId() == null) {
                t.setTripId(19);
            }
            return t;
        });
        service = new TripService(
                tripRepository,
                tripSequenceRepository,
                mock(VehicleService.class),
                mock(DriverService.class),
                mock(SupervisorService.class),
                mock(EmployeeService.class),
                buyingPartyService,
                sellingPartyService,
                tripRelations,
                partyOrderRelations,
                mock(PaymentService.class),
                mock(ExpensesService.class),
                tenantConfService,
                openTripSyncService,
                routeRepository);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void openTripCreationForcesCompletedAllowsOptionalFieldsAndSyncsActuals() {
        BuyingParty party = new BuyingParty();
        party.setId(2);
        SellingParty seller = new SellingParty();
        seller.setId(4);
        BuyingPartydto buyerDto = new BuyingPartydto();
        buyerDto.setOrder(List.of(new Order()));
        SellingPartydto sellerDto = new SellingPartydto();
        sellerDto.setOrder(List.of(new Order()));

        TripRetrieveResponse request = new TripRetrieveResponse();
        request.setTripType("OPEN");
        request.setStatus("Assigned");
        request.setDate(LocalDate.of(2026, 12, 23));
        request.setBuyingParties(List.of(buyerDto));
        request.setSellingParties(List.of(sellerDto));

        when(buyingPartyService.create(any())).thenReturn(party);
        when(sellingPartyService.create(any())).thenReturn(seller);
        when(tripRelations.findActiveByTripId(19)).thenReturn(List.of());

        TripRetrieveResponse created = service.createTrip(request);

        assertEquals("OPEN", created.getTripType());
        assertEquals("Completed", created.getStatus());
        verify(tenantConfService).requireFeatureEnabled(TenantConfService.OPEN_TRIPS_ENABLED);
        verify(openTripSyncService).syncFromPlannedTrip(19, request, 1L);
    }

    @Test
    void openTripCreationRejectsWhenFeatureFlagDisabled() {
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Feature disabled"))
                .when(tenantConfService).requireFeatureEnabled(TenantConfService.OPEN_TRIPS_ENABLED);

        TripRetrieveResponse request = new TripRetrieveResponse();
        request.setTripType("OPEN");

        ResponseStatusException error = assertThrows(ResponseStatusException.class, () -> service.createTrip(request));
        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        verify(tripRepository, never()).save(any());
    }

    @Test
    void openTripStatusOnlyUpdatePreservesRequestedStatusWithoutResyncingActuals() {
        Trip existing = new Trip();
        existing.setTripId(21);
        existing.setTenantId(1L);
        existing.setTripType("OPEN");
        existing.setStatus("Completed");
        when(tripRepository.findById(21)).thenReturn(Optional.of(existing));
        when(tripRelations.findActiveByTripId(21)).thenReturn(List.of());

        TripRetrieveResponse request = new TripRetrieveResponse();
        request.setStatus("In transit");

        TripRetrieveResponse updated = service.updateTrip(21, request).orElseThrow();

        assertEquals("In transit", updated.getStatus());
        assertEquals("OPEN", updated.getTripType());
        verify(openTripSyncService, never()).syncFromPlannedTrip(any(), any(), anyLong());
    }

    @Test
    void openTripPartyEditUpdateCompletesAndResyncsActuals() {
        Trip existing = new Trip();
        existing.setTripId(22);
        existing.setTenantId(1L);
        existing.setTripType("OPEN");
        existing.setStatus("In transit");
        when(tripRepository.findById(22)).thenReturn(Optional.of(existing));
        when(tripRelations.findActiveByTripId(22)).thenReturn(List.of());

        BuyingParty buyer = new BuyingParty();
        buyer.setId(2);
        when(buyingPartyService.findById(2)).thenReturn(Optional.of(buyer));
        when(buyingPartyService.update(any(), any())).thenReturn(Optional.of(buyer));

        BuyingPartydto buyerDto = new BuyingPartydto();
        buyerDto.setId(2);
        buyerDto.setOrder(List.of(new Order()));

        TripRetrieveResponse request = new TripRetrieveResponse();
        request.setStatus("Assigned");
        request.setBuyingParties(List.of(buyerDto));

        TripRetrieveResponse updated = service.updateTrip(22, request).orElseThrow();

        assertEquals("Completed", updated.getStatus());
        assertEquals("OPEN", updated.getTripType());
        verify(openTripSyncService).syncFromPlannedTrip(22, request, 1L);
    }

    @Test
    void createTripResolvesRouteNameFromRouteId() {
        Route route = new Route();
        route.setId(9);
        route.setTenantId(1L);
        route.setName("Pune - Mumbai");
        route.setIsActive(true);
        route.setIsDeleted(false);
        when(routeRepository.findById(9)).thenReturn(Optional.of(route));

        TripRetrieveResponse request = new TripRetrieveResponse();
        request.setDate(LocalDate.of(2026, 12, 26));
        request.setRouteId(9);

        TripRetrieveResponse created = service.createTrip(request);

        assertEquals(9, created.getRouteId());
        assertEquals("Pune - Mumbai", created.getRoute());
    }

    @Test
    void createTripRejectsRouteFromAnotherTenant() {
        Route route = new Route();
        route.setId(9);
        route.setTenantId(2L);
        route.setName("Other Tenant Route");
        when(routeRepository.findById(9)).thenReturn(Optional.of(route));

        TripRetrieveResponse request = new TripRetrieveResponse();
        request.setDate(LocalDate.of(2026, 12, 26));
        request.setRouteId(9);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> service.createTrip(request));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }
}
