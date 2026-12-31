package com.example.demo.service;

import com.example.demo.entity.Route;
import com.example.demo.repository.RouteRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;
import java.util.Optional;

@Service
public class RouteService extends CrudService<Route> {
    public RouteService(RouteRepository repository) {
        super(repository, Route::setId);
    }

    @Override
    @Transactional
    public Route create(Route route) {
        normalize(route, null);
        return super.create(route);
    }

    @Override
    @Transactional
    public Optional<Route> update(Integer id, Route route) {
        Optional<Route> existing = super.findById(id);
        if (existing.isEmpty()) {
            return Optional.empty();
        }
        normalize(route, existing.get());
        return super.update(id, route);
    }

    private void normalize(Route route, Route existing) {
        String rawPrefix = route.getBillPrefix();
        if (rawPrefix != null && !rawPrefix.trim().isEmpty()) {
            String normalizedPrefix = rawPrefix.trim().toUpperCase(Locale.ROOT);
            if (normalizedPrefix.length() > 20) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bill prefix must be 20 characters or fewer.");
            }
            route.setBillPrefix(normalizedPrefix);
        } else {
            route.setBillPrefix(null);
        }

        if (route.getBillSequence() == null) {
            route.setBillSequence(existing != null && existing.getBillSequence() != null
                    ? existing.getBillSequence()
                    : 0L);
        } else if (route.getBillSequence() < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bill sequence cannot be negative.");
        }
    }
}
