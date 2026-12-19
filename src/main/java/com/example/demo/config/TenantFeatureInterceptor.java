package com.example.demo.config;

import com.example.demo.service.TenantConfService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Enforces tenant-level module flags for logistics/trip and Layer Farm ERP routes.
 */
@Component
public class TenantFeatureInterceptor implements HandlerInterceptor {
    private final TenantConfService tenantConfService;

    public TenantFeatureInterceptor(TenantConfService tenantConfService) {
        this.tenantConfService = tenantConfService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String path = request.getRequestURI();
        if (path != null && path.startsWith("/api/layer")) {
            tenantConfService.requireFeatureEnabled(TenantConfService.LAYER_FARM_ERP_ENABLED);
        } else {
            tenantConfService.requireFeatureEnabled(TenantConfService.LOGISTICS_TRIPS_ENABLED);
        }
        return true;
    }
}
