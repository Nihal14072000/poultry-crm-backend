package com.example.demo.service;

import com.example.demo.entity.BuyingParty;
import com.example.demo.repository.BuyingPartyRepository;
import com.example.demo.security.TenantContext;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class BuyingPartyService extends CrudService<BuyingParty> {
    private static final Sort ALPHABETICAL_SORT = Sort.by(
            Sort.Order.asc("name").ignoreCase().nullsLast(),
            Sort.Order.asc("id"));

    private final BuyingPartyRepository repository;

    public BuyingPartyService(BuyingPartyRepository repository) {
        super(repository, BuyingParty::setId);
        this.repository = repository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<BuyingParty> findAll() {
        return findAll(ALPHABETICAL_SORT);
    }

    @Transactional(readOnly = true)
    public Page<BuyingParty> findPage(int page, int size, String search) {
        var pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), 100),
                ALPHABETICAL_SORT);
        long tenantId = TenantContext.requireTenantId();
        String trimmed = search == null ? "" : search.trim();
        if (trimmed.isEmpty()) {
            return repository.findByTenantIdAndIsActiveTrueAndIsDeletedFalse(tenantId, pageable);
        }
        return repository.searchActiveByTenantId(tenantId, trimmed, pageable);
    }
}
