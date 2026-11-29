package com.example.demo.repository;

import com.example.demo.entity.Order;
import com.example.demo.entity.PartyOrderRelation;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:party-order-relations;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;INIT=CREATE SCHEMA IF NOT EXISTS demo",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.default_schema=demo"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class PartyOrderRelationRepositoryIntegrationTest {

    @Autowired
    private PartyOrderRelationRepository repository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    void tripScopedLookupReturnsOnlyTheSelectedTripsProposedRelations() {
        Order firstTripOrder = persistOrder(7);
        Order secondTripOrder = persistOrder(8);
        Order legacyOrderWithoutTrip = persistOrder(null);

        PartyOrderRelation firstTripRelation = persistRelation(2, "B", firstTripOrder.getId());
        persistRelation(2, "B", secondTripOrder.getId());
        persistRelation(2, "B", legacyOrderWithoutTrip.getId());
        entityManager.flush();
        entityManager.clear();

        List<PartyOrderRelation> result =
                repository.findByPartyIdAndPartyTypeAndTripId(2, "B", 7);

        assertThat(result)
                .extracting(PartyOrderRelation::getRelationId)
                .containsExactly(firstTripRelation.getRelationId());
    }

    @Test
    void actualPickupAndDeliveryLookupsUsePartyMasterIdsAndDistinctPartyTypes() {
        Order actualPickupOrder = persistOrder(null);
        Order secondPickupOrder = persistOrder(null);
        Order actualDeliveryOrder = persistOrder(null);
        Order proposedOrder = persistOrder(7);

        PartyOrderRelation pickupRelation =
                persistRelation(250, "SUPPLIER_PICKUP", actualPickupOrder.getId());
        PartyOrderRelation secondPickupRelation =
                persistRelation(250, "SUPPLIER_PICKUP", secondPickupOrder.getId());
        PartyOrderRelation deliveryRelation =
                persistRelation(350, "VENDOR_DELIVERY", actualDeliveryOrder.getId());
        persistRelation(250, "B", proposedOrder.getId());
        persistRelation(350, "S", proposedOrder.getId());
        entityManager.flush();
        entityManager.clear();

        assertThat(repository.findByPartyIdAndPartyType(250, "SUPPLIER_PICKUP"))
                .extracting(PartyOrderRelation::getRelationId)
                .containsExactly(pickupRelation.getRelationId(), secondPickupRelation.getRelationId());
        assertThat(repository.findByPartyIdAndPartyType(350, "VENDOR_DELIVERY"))
                .extracting(PartyOrderRelation::getRelationId)
                .containsExactly(deliveryRelation.getRelationId());
    }

    @Test
    void partyPageCanAggregateActualOrdersAcrossTripsWhileDeliveryLookupStaysTripScoped() {
        Order firstTripOrder = persistOrder(10);
        Order secondTripOrder = persistOrder(20);

        persistRelation(250, "VENDOR_DELIVERY", firstTripOrder.getId());
        persistRelation(250, "VENDOR_DELIVERY", secondTripOrder.getId());
        entityManager.flush();
        entityManager.clear();

        List<Order> partyPageOrders =
                orderRepository.findActiveByPartyIdAndPartyType(1L, 250, "VENDOR_DELIVERY");
        List<Order> deliveryScreenOrders =
                orderRepository.findActiveByTripIdAndPartyIdAndPartyType(
                        1L, 10, 250, "VENDOR_DELIVERY");

        assertThat(partyPageOrders)
                .extracting(Order::getId)
                .containsExactlyInAnyOrder(firstTripOrder.getId(), secondTripOrder.getId());
        assertThat(deliveryScreenOrders)
                .extracting(Order::getId)
                .containsExactly(firstTripOrder.getId());
    }

    @Test
    void sumsActualOrderWeightTimesRateAcrossTripsAndForASpecificTrip() {
        Order firstTripOrder = persistOrder(10);
        firstTripOrder.setWeight(new BigDecimal("10.00"));
        firstTripOrder.setRate(new BigDecimal("5.00"));
        entityManager.merge(firstTripOrder);

        Order secondTripOrder = persistOrder(20);
        secondTripOrder.setWeight(new BigDecimal("20.00"));
        secondTripOrder.setRate(new BigDecimal("5.00"));
        entityManager.merge(secondTripOrder);

        persistRelation(250, "SUPPLIER_PICKUP", firstTripOrder.getId());
        persistRelation(250, "SUPPLIER_PICKUP", secondTripOrder.getId());
        entityManager.flush();
        entityManager.clear();

        assertThat(orderRepository.sumActiveOrderWeightTimesRateByPartyIdAndPartyType(
                1L, 250, "SUPPLIER_PICKUP"
        )).isEqualByComparingTo("150.00");
        assertThat(orderRepository.sumActiveOrderWeightTimesRateByTripIdAndPartyIdAndPartyType(
                1L, 10, 250, "SUPPLIER_PICKUP"
        )).isEqualByComparingTo("50.00");
        assertThat(orderRepository.sumActiveOrderWeightTimesRateByTripIdAndPartyIdAndPartyType(
                1L, 20, 250, "SUPPLIER_PICKUP"
        )).isEqualByComparingTo("100.00");
    }

    @Test
    void sumsActiveOrderWeightTimesRateForTheRequestedPartyAndType() {
        Order matchingOrder = persistOrder(null);
        matchingOrder.setWeight(new BigDecimal("12.50"));
        matchingOrder.setRate(new BigDecimal("4.00"));
        entityManager.merge(matchingOrder);

        Order otherPartyOrder = persistOrder(null);
        otherPartyOrder.setWeight(new BigDecimal("100.00"));
        otherPartyOrder.setRate(new BigDecimal("10.00"));
        entityManager.merge(otherPartyOrder);

        persistRelation(250, "SUPPLIER_PICKUP", matchingOrder.getId());
        persistRelation(260, "SUPPLIER_PICKUP", otherPartyOrder.getId());
        entityManager.flush();
        entityManager.clear();

        assertThat(orderRepository.sumActiveOrderWeightTimesRateByPartyIdAndPartyType(
                1L, 250, "SUPPLIER_PICKUP"
        )).isEqualByComparingTo("50.00");
        assertThat(orderRepository.sumActiveOrderWeightTimesRateByPartyIdAndPartyType(
                1L, 99, "SUPPLIER_PICKUP"
        )).isEqualByComparingTo("0");
    }

    private Order persistOrder(Integer tripId) {
        Order order = new Order();
        order.setTripId(tripId);
        order.setIsActive(true);
        order.setIsDeleted(false);
        entityManager.persist(order);
        entityManager.flush();
        return order;
    }

    private PartyOrderRelation persistRelation(Integer partyId, String partyType, Integer orderId) {
        PartyOrderRelation relation = new PartyOrderRelation();
        relation.setPartyId(partyId);
        relation.setPartyType(partyType);
        relation.setOrderId(orderId);
        relation.setIsActive(true);
        relation.setIsDeleted(false);
        entityManager.persist(relation);
        return relation;
    }
}
