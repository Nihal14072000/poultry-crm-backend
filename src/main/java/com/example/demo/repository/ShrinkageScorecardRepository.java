package com.example.demo.repository;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Repository
public class ShrinkageScorecardRepository {
    private final JdbcClient jdbc;

    public ShrinkageScorecardRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<TripMetrics> fetchCompletedTripMetrics(long tenantId, LocalDate fromDate, LocalDate toDate) {
        return jdbc.sql("""
                select
                    t.trip_id,
                    t.driver_id,
                    e.name as driver_name,
                    t.vehicle_id,
                    coalesce(nullif(trim(v.veh_number), ''), nullif(trim(v.registration_no), ''), v.name) as vehicle_name,
                    t.route,
                    coalesce(p.loaded_birds, 0) as loaded_birds,
                    coalesce(p.loaded_weight, 0) as loaded_weight,
                    coalesce(d.delivered_birds, 0) as delivered_birds,
                    coalesce(d.delivered_weight, 0) as delivered_weight,
                    coalesce(m.mortality_birds, 0) as mortality_birds
                from demo.trip t
                left join demo.employee e
                  on e.id = t.driver_id
                 and e.tenant_id = t.tenant_id
                left join demo.vehicle v
                  on v.id = t.vehicle_id
                 and v.tenant_id = t.tenant_id
                left join lateral (
                    select
                        coalesce(sum(case when lower(coalesce(ot.name, '')) <> 'feed' then coalesce(o.qty, 0) else 0 end), 0) as loaded_birds,
                        coalesce(sum(coalesce(o.weight, 0)), 0) as loaded_weight
                    from demo."order" o
                    join demo.party_order_relation por
                      on por.order_id = o.id
                     and por.tenant_id = o.tenant_id
                     and por.party_type = 'SUPPLIER_PICKUP'
                     and por.is_active is true
                     and por.is_deleted is false
                    left join demo.order_type ot on ot.id = o.order_type_id
                    where o.tenant_id = t.tenant_id
                      and o.trip_id = t.trip_id
                      and o.isactive is true
                      and o.isdeleted is false
                ) p on true
                left join lateral (
                    select
                        coalesce(sum(case when lower(coalesce(ot.name, '')) <> 'feed' then coalesce(o.qty, 0) else 0 end), 0) as delivered_birds,
                        coalesce(sum(coalesce(o.weight, 0)), 0) as delivered_weight
                    from demo."order" o
                    join demo.party_order_relation por
                      on por.order_id = o.id
                     and por.tenant_id = o.tenant_id
                     and por.party_type = 'VENDOR_DELIVERY'
                     and por.is_active is true
                     and por.is_deleted is false
                    left join demo.order_type ot on ot.id = o.order_type_id
                    where o.tenant_id = t.tenant_id
                      and o.trip_id = t.trip_id
                      and o.isactive is true
                      and o.isdeleted is false
                ) d on true
                left join lateral (
                    select coalesce(sum(coalesce(mort.combined_mortality, 0)), 0) as mortality_birds
                    from demo.mortality mort
                    where mort.tenant_id = t.tenant_id
                      and mort.trip_id = t.trip_id
                      and mort.isactive is true
                      and mort.isdeleted is false
                ) m on true
                where t.tenant_id = :tenantId
                  and lower(coalesce(t.status, '')) = 'completed'
                  and (cast(:fromDate as date) is null or t."date" >= :fromDate)
                  and (cast(:toDate as date) is null or t."date" <= :toDate)
                """)
                .param("tenantId", tenantId)
                .param("fromDate", fromDate)
                .param("toDate", toDate)
                .query((rs, rowNum) -> new TripMetrics(
                        rs.getInt("trip_id"),
                        rs.getObject("driver_id", Integer.class),
                        rs.getString("driver_name"),
                        rs.getObject("vehicle_id", Integer.class),
                        rs.getString("vehicle_name"),
                        rs.getString("route"),
                        rs.getLong("loaded_birds"),
                        rs.getBigDecimal("loaded_weight"),
                        rs.getLong("delivered_birds"),
                        rs.getBigDecimal("delivered_weight"),
                        rs.getLong("mortality_birds")
                ))
                .list();
    }

    public List<SupplierTripPickup> fetchCompletedSupplierPickups(long tenantId, LocalDate fromDate, LocalDate toDate) {
        return jdbc.sql("""
                select
                    o.trip_id,
                    por.party_id as supplier_id,
                    coalesce(bp.name, concat('Supplier #', por.party_id)) as supplier_name,
                    coalesce(sum(case when lower(coalesce(ot.name, '')) <> 'feed' then coalesce(o.qty, 0) else 0 end), 0) as loaded_birds,
                    coalesce(sum(coalesce(o.weight, 0)), 0) as loaded_weight
                from demo."order" o
                join demo.trip t
                  on t.trip_id = o.trip_id
                 and t.tenant_id = o.tenant_id
                join demo.party_order_relation por
                  on por.order_id = o.id
                 and por.tenant_id = o.tenant_id
                 and por.party_type = 'SUPPLIER_PICKUP'
                 and por.is_active is true
                 and por.is_deleted is false
                left join demo.buying_party bp
                  on bp.id = por.party_id
                 and bp.tenant_id = o.tenant_id
                left join demo.order_type ot on ot.id = o.order_type_id
                where o.tenant_id = :tenantId
                  and lower(coalesce(t.status, '')) = 'completed'
                  and (cast(:fromDate as date) is null or t."date" >= :fromDate)
                  and (cast(:toDate as date) is null or t."date" <= :toDate)
                  and o.isactive is true
                  and o.isdeleted is false
                group by o.trip_id, por.party_id, bp.name
                """)
                .param("tenantId", tenantId)
                .param("fromDate", fromDate)
                .param("toDate", toDate)
                .query((rs, rowNum) -> new SupplierTripPickup(
                        rs.getInt("trip_id"),
                        rs.getInt("supplier_id"),
                        rs.getString("supplier_name"),
                        rs.getLong("loaded_birds"),
                        rs.getBigDecimal("loaded_weight")
                ))
                .list();
    }

    public record TripMetrics(
            int tripId,
            Integer driverId,
            String driverName,
            Integer vehicleId,
            String vehicleName,
            String route,
            long loadedBirds,
            BigDecimal loadedWeight,
            long deliveredBirds,
            BigDecimal deliveredWeight,
            long mortalityBirds
    ) {}

    public record SupplierTripPickup(
            int tripId,
            int supplierId,
            String supplierName,
            long loadedBirds,
            BigDecimal loadedWeight
    ) {}
}
