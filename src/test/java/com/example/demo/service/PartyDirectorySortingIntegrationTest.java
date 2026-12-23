package com.example.demo.service;

import com.example.demo.entity.BuyingParty;
import com.example.demo.entity.SellingParty;
import com.example.demo.repository.BuyingPartyRepository;
import com.example.demo.repository.SellingPartyRepository;
import com.example.demo.security.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:party-sorting;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;INIT=CREATE SCHEMA IF NOT EXISTS demo",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.default_schema=demo"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class PartyDirectorySortingIntegrationTest {

    @Autowired
    private BuyingPartyRepository buyingPartyRepository;

    @Autowired
    private SellingPartyRepository sellingPartyRepository;

    private BuyingPartyService buyingPartyService;
    private SellingPartyService sellingPartyService;

    @BeforeEach
    void setUp() {
        TenantContext.setTenantId(1L);
        buyingPartyService = new BuyingPartyService(buyingPartyRepository);
        sellingPartyService = new SellingPartyService(sellingPartyRepository);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void buyingPartiesSortAlphabeticallyCaseInsensitiveInFindAllAndFindPage() {
        saveBuyingParty("Zebra Farms", 1L, true, false, 1);
        saveBuyingParty("alpha Agro", 1L, true, false, 3);
        saveBuyingParty("Beta Poultry", 1L, true, false, 2);
        saveBuyingParty("Arjun Traders", 1L, true, false, 4);
        saveBuyingParty("Deleted Party", 1L, true, true, 5);
        saveBuyingParty("Other Tenant", 2L, true, false, 6);

        List<String> findAllNames = buyingPartyService.findAll().stream()
                .map(BuyingParty::getName)
                .toList();
        assertThat(findAllNames).containsExactly("alpha Agro", "Arjun Traders", "Beta Poultry", "Zebra Farms");

        List<String> pagedNames = buyingPartyService.findPage(0, 10, "").getContent().stream()
                .map(BuyingParty::getName)
                .toList();
        assertThat(pagedNames).containsExactly("alpha Agro", "Arjun Traders", "Beta Poultry", "Zebra Farms");

        List<String> searchedNames = buyingPartyService.findPage(0, 10, "a").getContent().stream()
                .map(BuyingParty::getName)
                .toList();
        assertThat(searchedNames).containsExactly("alpha Agro", "Arjun Traders", "Beta Poultry", "Zebra Farms");
    }

    @Test
    void sellingPartiesSortAlphabeticallyCaseInsensitiveInFindAllAndFindPage() {
        saveSellingParty("Zenith Foods", 1L, true, false, 1);
        saveSellingParty("bhavani Store", 1L, true, false, 3);
        saveSellingParty("Anand Poultry", 1L, true, false, 2);
        saveSellingParty("aman Traders", 1L, true, false, 4);
        saveSellingParty("Inactive Buyer", 1L, false, false, 5);
        saveSellingParty("Other Tenant", 2L, true, false, 6);

        List<String> findAllNames = sellingPartyService.findAll().stream()
                .map(SellingParty::getName)
                .toList();
        assertThat(findAllNames).containsExactly("aman Traders", "Anand Poultry", "bhavani Store", "Zenith Foods");

        List<String> pagedNames = sellingPartyService.findPage(0, 10, "").getContent().stream()
                .map(SellingParty::getName)
                .toList();
        assertThat(pagedNames).containsExactly("aman Traders", "Anand Poultry", "bhavani Store", "Zenith Foods");

        List<String> searchedNames = sellingPartyService.findPage(0, 10, "an").getContent().stream()
                .map(SellingParty::getName)
                .toList();
        assertThat(searchedNames).containsExactly("aman Traders", "Anand Poultry", "bhavani Store");
    }

    private BuyingParty saveBuyingParty(String name, Long tenantId, boolean active, boolean deleted, int daysAgo) {
        BuyingParty party = new BuyingParty();
        party.setTenantId(tenantId);
        party.setName(name);
        party.setIsActive(active);
        party.setIsDeleted(deleted);
        party.setCreateDate(LocalDateTime.now().minusDays(daysAgo));
        return buyingPartyRepository.saveAndFlush(party);
    }

    private SellingParty saveSellingParty(String name, Long tenantId, boolean active, boolean deleted, int daysAgo) {
        SellingParty party = new SellingParty();
        party.setTenantId(tenantId);
        party.setName(name);
        party.setIsActive(active);
        party.setIsDeleted(deleted);
        party.setCreateDate(LocalDateTime.now().minusDays(daysAgo));
        return sellingPartyRepository.saveAndFlush(party);
    }
}
