package com.example.demo.repository;

import com.example.demo.entity.Payment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface PaymentRepository extends JpaRepository<Payment, Integer> {
    List<Payment> findByTripId(Integer tripId);

    @Query("""
            select p from Payment p
            where p.tripId = :tripId
              and p.isActive = true
              and p.isDeleted = false
            order by case when p.createDate is null then 1 else 0 end, p.createDate desc
            """)
    List<Payment> findActiveByTripIdOrderByCreateDateDesc(@Param("tripId") Integer tripId);
    List<Payment> findByBuyingPartyId(Integer buyingPartyId);
    List<Payment> findBySellingPartyId(Integer sellingPartyId);

    @Query("""
            select sum(p.amount)
            from Payment p
            where p.tenantId = :tenantId
              and ((:partyType = 'B' and p.buyingPartyId = :partyId)
                or (:partyType = 'S' and p.sellingPartyId = :partyId))
              and (:startDate is null or p.paymentDate >= :startDate)
              and (:endDate is null or p.paymentDate <= :endDate)
              and p.status = 'COMPLETED'
              and p.isActive = true
              and p.isDeleted = false
            """)
    BigDecimal sumCompletedPaymentsByParty(
            @Param("tenantId") Long tenantId,
            @Param("partyId") Integer partyId,
            @Param("partyType") String partyType,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate
    );

    @Modifying
    @Query("delete from Payment p where p.tripId = :tripId")
    void deleteByTripId(@Param("tripId") Integer tripId);

    @Query("""
            select p from Payment p
            where p.tenantId = :tenantId
              and p.isActive = true
              and p.isDeleted = false
              and (:tripId is null or p.tripId = :tripId)
              and (:status is null or p.status = :status)
              and (:paymentType is null or p.paymentType = :paymentType)
              and (:partyId is null
                   or (:partyTyp = 'B' and p.buyingPartyId = :partyId)
                   or (:partyTyp = 'S' and p.sellingPartyId = :partyId)
                   or (:partyTyp is null and (p.buyingPartyId = :partyId or p.sellingPartyId = :partyId)))
              and (:q is null or lower(coalesce(p.externalReference, '')) like :q
                   or lower(coalesce(p.billNumber, '')) like :q
                   or lower(coalesce(p.note, '')) like :q
                   or lower(coalesce(p.paymentMethod, '')) like :q
                   or lower(coalesce(p.paymentType, '')) like :q
                   or lower(coalesce(p.status, '')) like :q)
            """)
    Page<Payment> findPage(
            @Param("tenantId") Long tenantId,
            @Param("tripId") Integer tripId,
            @Param("status") String status,
            @Param("paymentType") String paymentType,
            @Param("partyId") Integer partyId,
            @Param("partyTyp") String partyTyp,
            @Param("q") String q,
            Pageable pageable
    );

    @Query("""
            select p.buyingPartyId, coalesce(sum(p.amount), 0)
            from Payment p
            where p.tenantId = :tenantId
              and p.buyingPartyId is not null
              and p.status = 'COMPLETED'
              and p.isActive = true
              and p.isDeleted = false
            group by p.buyingPartyId
            """)
    List<Object[]> sumCompletedPaymentsByBuyingParty(@Param("tenantId") Long tenantId);

    @Query("""
            select p.sellingPartyId, coalesce(sum(p.amount), 0)
            from Payment p
            where p.tenantId = :tenantId
              and p.sellingPartyId is not null
              and p.status = 'COMPLETED'
              and p.isActive = true
              and p.isDeleted = false
            group by p.sellingPartyId
            """)
    List<Object[]> sumCompletedPaymentsBySellingParty(@Param("tenantId") Long tenantId);
}
