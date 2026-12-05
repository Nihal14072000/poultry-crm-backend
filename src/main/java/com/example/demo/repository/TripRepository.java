package com.example.demo.repository;

import com.example.demo.entity.Trip;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface TripRepository extends JpaRepository<Trip, Integer> {
    @Query("""
            select t from Trip t
            where t.tenantId = :tenantId
            order by case when t.date is null then 1 else 0 end, t.date desc, t.tripId desc
            """)
    List<Trip> findAllByTenantIdOrderByDateDesc(@Param("tenantId") Long tenantId, Pageable pageable);

    @Query("""
            select t from Trip t
            where t.tenantId = :tenantId
              and (:driverId is null or t.driverId = :driverId)
              and (:supervisorId is null or t.supervisorId = :supervisorId)
            """)
    Page<Trip> findPage(
            @Param("tenantId") Long tenantId,
            @Param("driverId") Integer driverId,
            @Param("supervisorId") Integer supervisorId,
            Pageable pageable
    );
    @Query(value = """
            select coalesce(max(cast(substring(trip_number from '([0-9]+)$') as integer)), 0)
            from demo.trip
            where tenant_id = :tenantId
              and trip_number ~ '[0-9]+$'
            """, nativeQuery = true)
    int findMaxTripNumberSequence(@Param("tenantId") Long tenantId);
}
