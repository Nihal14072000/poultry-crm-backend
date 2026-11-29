package com.example.demo.service;

import com.example.demo.dto.SupplierPickupRetrieveResponse;
import com.example.demo.entity.BuyingParty;
import com.example.demo.entity.Order;
import com.example.demo.entity.SupplierPickup;
import com.example.demo.repository.SupplierPickupRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
public class SupplierPickupService extends CrudService<SupplierPickup> {
    private final BuyingPartyService buyingPartyService;
    private final OrderService orderService;
    private final PartyOrderRelationService partyOrderRelationService;

    public SupplierPickupService(
            SupplierPickupRepository repository,
            BuyingPartyService buyingPartyService,
            OrderService orderService,
            PartyOrderRelationService partyOrderRelationService
    ) {
        super(repository, SupplierPickup::setId);
        this.buyingPartyService = buyingPartyService;
        this.orderService = orderService;
        this.partyOrderRelationService = partyOrderRelationService;
    }

    @Override
    @Transactional(readOnly = true)
    public List<SupplierPickup> findAll() {
        return findAll(Sort.by(Sort.Order.desc("createdDate").nullsLast()));
    }

    @Transactional(readOnly = true)
    public Optional<SupplierPickupRetrieveResponse> retrieve(Integer pickupId) {
        return findById(pickupId).map(this::toResponse);
    }

    @Transactional
    public SupplierPickupRetrieveResponse createAndRetrieve(SupplierPickup pickup) {
        return toResponse(super.create(pickup));
    }

    @Override
    @Transactional
    public Optional<SupplierPickup> update(Integer id, SupplierPickup pickup) {
        Optional<SupplierPickup> existing = super.findById(id);
        if (existing.isEmpty()) {
            return Optional.empty();
        }
        SupplierPickup current = existing.get();
        pickup.setIsActive(current.getIsActive());
        pickup.setIsDeleted(current.getIsDeleted());
        return super.update(id, pickup);
    }

    private SupplierPickupRetrieveResponse toResponse(SupplierPickup pickup) {
        BuyingParty buyingParty = pickup.getBuyingPartyId() == null
                ? null
                : buyingPartyService.findById(pickup.getBuyingPartyId()).orElse(null);

        return SupplierPickupRetrieveResponse.builder()
                .id(pickup.getId())
                .buyingParty(buyingParty)
                .actualOrders(pickup.getBuyingPartyId() == null
                        ? List.of()
                        : partyOrderRelationService.findActiveOrders(
                                pickup.getBuyingPartyId(), PartyOrderRelationService.SUPPLIER_PICKUP_PARTY_TYPE))
                .note(pickup.getNote())
                .isActive(pickup.getIsActive())
                .isDeleted(pickup.getIsDeleted())
                .createDate(pickup.getCreatedDate())
                .updatedDate(pickup.getUpdatedDate())
                .createdBy(pickup.getCreatedBy())
                .updatedBy(pickup.getUpdatedBy())
                .build();
    }
}
