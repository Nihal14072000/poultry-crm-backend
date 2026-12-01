package com.example.demo.repository;

import com.example.demo.entity.Order;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public interface OrderRepository extends JpaRepository<Order, Integer> {
    @Modifying
    @Query("delete from Order o where o.tripId = :tripId and o.tenantId = :tenantId")
    void deleteByTripIdAndTenantId(
            @Param("tripId") Integer tripId,
            @Param("tenantId") Long tenantId
    );

    @Query("""
            select coalesce(sum(coalesce(o.weight, 0) * coalesce(o.rate, 0)), 0)
            from Order o
            where o.tenantId = :tenantId
              and o.tripId = :tripId
              and o.isActive = true
              and o.isDeleted = false
              and exists (
                  select relation.relationId
                  from PartyOrderRelation relation
                  where relation.orderId = o.id
                    and relation.tenantId = :tenantId
                    and relation.partyId = :partyId
                    and relation.partyType = :partyType
                    and relation.isActive = true
                    and relation.isDeleted = false
              )
            """)
    BigDecimal sumActiveOrderWeightTimesRateByTripIdAndPartyIdAndPartyType(
            @Param("tenantId") Long tenantId,
            @Param("tripId") Integer tripId,
            @Param("partyId") Integer partyId,
            @Param("partyType") String partyType
    );

    @Query("""
            select o from Order o
            where o.tenantId = :tenantId
              and o.isActive = true
              and o.isDeleted = false
              and (:startDate is null or o.createDate >= :startDate)
              and (:endDateExclusive is null or o.createDate < :endDateExclusive)
            order by case when o.createDate is null then 1 else 0 end, o.createDate desc
            """)
    List<Order> findActiveInDateRange(
            @Param("tenantId") Long tenantId,
            @Param("startDate") LocalDateTime startDate,
            @Param("endDateExclusive") LocalDateTime endDateExclusive
    );

    @Query("""
            select o from Order o
            where o.tenantId = :tenantId
              and o.isActive = true
              and o.isDeleted = false
              and exists (
                  select relation.relationId
                  from PartyOrderRelation relation
                  where relation.orderId = o.id
                    and relation.tenantId = :tenantId
                    and relation.partyId = :partyId
                    and relation.partyType = :partyType
                    and relation.isActive = true
                    and relation.isDeleted = false
              )
            order by case when o.createDate is null then 1 else 0 end, o.createDate desc
            """)
    List<Order> findActiveByPartyIdAndPartyType(
            @Param("tenantId") Long tenantId,
            @Param("partyId") Integer partyId,
            @Param("partyType") String partyType
    );

    @Query("""
            select coalesce(sum(coalesce(o.weight, 0) * coalesce(o.rate, 0)), 0)
            from Order o
            where o.tenantId = :tenantId
              and o.isActive = true
              and o.isDeleted = false
              and exists (
                  select relation.relationId
                  from PartyOrderRelation relation
                  where relation.orderId = o.id
                    and relation.tenantId = :tenantId
                    and relation.partyId = :partyId
                    and relation.partyType = :partyType
                    and relation.isActive = true
                    and relation.isDeleted = false
              )
            """)
    BigDecimal sumActiveOrderWeightTimesRateByPartyIdAndPartyType(
            @Param("tenantId") Long tenantId,
            @Param("partyId") Integer partyId,
            @Param("partyType") String partyType
    );

    @Query("""
            select o from Order o
            where o.tenantId = :tenantId
              and o.isActive = true
              and o.isDeleted = false
              and (:startDate is null or o.createDate >= :startDate)
              and (:endDateExclusive is null or o.createDate < :endDateExclusive)
              and exists (
                  select relation.relationId
                  from PartyOrderRelation relation
                  where relation.orderId = o.id
                    and relation.tenantId = :tenantId
                    and relation.partyId = :partyId
                    and relation.partyType = :partyType
                    and relation.isActive = true
                    and relation.isDeleted = false
              )
            order by case when o.createDate is null then 1 else 0 end, o.createDate desc
            """)
    List<Order> findActiveByPartyIdAndPartyTypeInDateRange(
            @Param("tenantId") Long tenantId,
            @Param("partyId") Integer partyId,
            @Param("partyType") String partyType,
            @Param("startDate") LocalDateTime startDate,
            @Param("endDateExclusive") LocalDateTime endDateExclusive
    );

    @Query("""
            select o from Order o
            where o.tenantId = :tenantId
              and o.tripId = :tripId
              and o.isActive = true
              and o.isDeleted = false
              and exists (
                  select relation.relationId
                  from PartyOrderRelation relation
                  where relation.orderId = o.id
                    and relation.tenantId = :tenantId
                    and relation.partyId = :partyId
                    and relation.partyType = :partyType
                    and relation.isActive = true
                    and relation.isDeleted = false
              )
            order by case when o.createDate is null then 1 else 0 end, o.createDate desc
            """)
    List<Order> findActiveByTripIdAndPartyIdAndPartyType(
            @Param("tenantId") Long tenantId,
            @Param("tripId") Integer tripId,
            @Param("partyId") Integer partyId,
            @Param("partyType") String partyType
    );

    @Query("""
            select relation.partyId, coalesce(sum(coalesce(orderRecord.weight, 0) * coalesce(orderRecord.rate, 0)), 0)
            from PartyOrderRelation relation, Order orderRecord
            where relation.tenantId = :tenantId
              and relation.partyType = :partyType
              and relation.isActive = true
              and relation.isDeleted = false
              and relation.orderId = orderRecord.id
              and relation.relationId = (
                  select min(duplicateRelation.relationId)
                  from PartyOrderRelation duplicateRelation
                  where duplicateRelation.tenantId = :tenantId
                    and duplicateRelation.partyId = relation.partyId
                    and duplicateRelation.orderId = relation.orderId
                    and duplicateRelation.partyType = :partyType
                    and duplicateRelation.isActive = true
                    and duplicateRelation.isDeleted = false
              )
              and orderRecord.tenantId = :tenantId
              and orderRecord.isActive = true
              and orderRecord.isDeleted = false
            group by relation.partyId
            """)
    List<Object[]> sumActiveOrderTotalsByPartyType(
            @Param("tenantId") Long tenantId,
            @Param("partyType") String partyType
    );
}
