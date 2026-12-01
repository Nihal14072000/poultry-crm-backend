package com.example.demo.service;

import com.example.demo.entity.Order;
import com.example.demo.repository.OrderRepository;
import com.example.demo.repository.PartyOrderRelationRepository;
import com.example.demo.security.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class OrderService extends CrudService<Order> {
    private final OrderRepository repository;
    private final PartyOrderRelationRepository partyOrderRelationRepository;

    public OrderService(
            OrderRepository repository,
            PartyOrderRelationRepository partyOrderRelationRepository
    ) {
        super(repository, Order::setId);
        this.repository = repository;
        this.partyOrderRelationRepository = partyOrderRelationRepository;
    }

    @Transactional
    public void deleteByTripId(Integer tripId) {
        long tenantId = TenantContext.requireTenantId();
        partyOrderRelationRepository.deleteByTripIdAndTenantId(tripId, tenantId);
        repository.deleteByTripIdAndTenantId(tripId, tenantId);
    }

    @Override
    @Transactional
    public boolean delete(Integer id) {
        long tenantId = TenantContext.requireTenantId();
        if (findById(id).isEmpty()) {
            return false;
        }
        partyOrderRelationRepository.deleteByOrderIdAndTenantId(id, tenantId);
        return super.delete(id);
    }

    public List<Order> findAll(LocalDate startDate, LocalDate endDate) {
        return repository.findActiveInDateRange(TenantContext.requireTenantId(), startOfDay(startDate), startOfNextDay(endDate));
    }

    public List<Order> findActiveByPartyIdAndPartyType(Integer partyId, String partyType) {
        return repository.findActiveByPartyIdAndPartyType(TenantContext.requireTenantId(), partyId, partyType);
    }

    public BigDecimal sumActiveOrderWeightTimesRateByPartyIdAndPartyType(
            Integer partyId,
            String partyType
    ) {
        return repository.sumActiveOrderWeightTimesRateByPartyIdAndPartyType(TenantContext.requireTenantId(), partyId, partyType);
    }

    public BigDecimal sumActiveOrderWeightTimesRateByTripIdAndPartyIdAndPartyType(
            Integer tripId,
            Integer partyId,
            String partyType
    ) {
        return repository.sumActiveOrderWeightTimesRateByTripIdAndPartyIdAndPartyType(
                TenantContext.requireTenantId(), tripId, partyId, partyType);
    }

    public List<Order> findActiveByPartyIdAndPartyType(
            Integer partyId,
            String partyType,
            LocalDate startDate,
            LocalDate endDate
    ) {
        return repository.findActiveByPartyIdAndPartyTypeInDateRange(
                TenantContext.requireTenantId(), partyId, partyType, startOfDay(startDate), startOfNextDay(endDate)
        );
    }

    private LocalDateTime startOfDay(LocalDate date) {
        return date == null ? null : date.atStartOfDay();
    }

    private LocalDateTime startOfNextDay(LocalDate date) {
        return date == null ? null : date.plusDays(1).atStartOfDay();
    }

    public List<Order> findActiveByTripIdAndPartyIdAndPartyType(
            Integer tripId,
            Integer partyId,
            String partyType
    ) {
        return repository.findActiveByTripIdAndPartyIdAndPartyType(TenantContext.requireTenantId(), tripId, partyId, partyType);
    }
}
