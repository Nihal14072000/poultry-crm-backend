package com.example.demo.repository;

import com.example.demo.entity.Trip;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface TripRepository extends JpaRepository<Trip, Integer> {
    @Query(value = """
            select t from Trip t
            where t.tenantId = :tenantId
            order by case when t.date is null then 1 else 0 end, t.date desc, t.tripId desc
            """,
            countQuery = "select count(t) from Trip t where t.tenantId = :tenantId")
    Page<Trip> findRecentTripsByTenantId(@Param("tenantId") Long tenantId, Pageable pageable);

    @Query("""
            select count(t) from Trip t
            where t.tenantId = :tenantId
              and (t.status is null or lower(t.status) not in ('completed', 'closed', 'deleted'))
            """)
    long countActiveTripsByTenantId(@Param("tenantId") Long tenantId);

    @Query("""
            select t from Trip t
            where t.tenantId = :tenantId
            order by case when t.date is null then 1 else 0 end, t.date desc, t.tripId desc
            """)
    List<Trip> findAllByTenantIdOrderByDateDesc(@Param("tenantId") Long tenantId);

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
}
