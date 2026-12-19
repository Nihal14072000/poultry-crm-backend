package com.example.demo.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class CorsConfig implements WebMvcConfigurer {
    private final TenantFeatureInterceptor tenantFeatureInterceptor;

    public CorsConfig(TenantFeatureInterceptor tenantFeatureInterceptor) {
        this.tenantFeatureInterceptor = tenantFeatureInterceptor;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**")
                .allowedOrigins("*")
                .allowedMethods("*")
                .allowedHeaders("*");
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(tenantFeatureInterceptor)
                .addPathPatterns(
                        "/api/trips/**",
                        "/api/deliveries/**",
                        "/api/vendor-deliveries/**",
                        "/api/supplier-pickups/**",
                        "/api/vehicles/**",
                        "/api/people-logistics/**",
                        "/api/layer/**"
                );
    }
}
