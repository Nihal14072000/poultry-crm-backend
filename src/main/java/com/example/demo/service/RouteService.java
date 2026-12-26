package com.example.demo.service;

import com.example.demo.entity.Route;
import com.example.demo.repository.RouteRepository;
import org.springframework.stereotype.Service;

@Service
public class RouteService extends CrudService<Route> {
    public RouteService(RouteRepository repository) {
        super(repository, Route::setId);
    }
}
