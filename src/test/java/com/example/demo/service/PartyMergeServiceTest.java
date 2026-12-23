package com.example.demo.service;

import com.example.demo.dto.PartyMergeDtos.PartyMergeRequest;
import com.example.demo.entity.BuyingParty;
import com.example.demo.entity.Role;
import com.example.demo.entity.SellingParty;
import com.example.demo.entity.UserAccount;
import com.example.demo.entity.AppRole;
import com.example.demo.repository.BuyingPartyRepository;
import com.example.demo.repository.EmployeeRepository;
import com.example.demo.repository.SellingPartyRepository;
import com.example.demo.repository.UserAccountRepository;
import com.example.demo.security.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PartyMergeServiceTest {
    private TenantConfService tenantConfService;
    private UserAccountRepository userAccounts;
    private EmployeeRepository employees;
    private RoleService roleService;
    private BuyingPartyRepository buyingPartyRepository;
    private SellingPartyRepository sellingPartyRepository;
    private PartyMergeService service;

    @BeforeEach
    void setUp() {
        TenantContext.setTenantId(1L);
        tenantConfService = mock(TenantConfService.class);
        userAccounts = mock(UserAccountRepository.class);
        employees = mock(EmployeeRepository.class);
        roleService = mock(RoleService.class);
        buyingPartyRepository = mock(BuyingPartyRepository.class);
        sellingPartyRepository = mock(SellingPartyRepository.class);
        JdbcClient dummyJdbc = JdbcClient.create(new DriverManagerDataSource("jdbc:invalid:none"));
        service = new PartyMergeService(
                dummyJdbc, null, tenantConfService, userAccounts, employees, roleService,
                buyingPartyRepository, sellingPartyRepository);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    void mergeRejectsWhenFeatureFlagDisabled() {
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Disabled"))
                .when(tenantConfService).requireFeatureEnabled(TenantConfService.PARTY_MERGE_ENABLED);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.previewBuyingMerge(new PartyMergeRequest(1, 2)));
        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
    }

    @Test
    void mergeRejectsNonAdminUser() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "booker@test", "pw", List.of(new SimpleGrantedAuthority("ROLE_EMPLOYEE"))));
        UserAccount bookerAccount = new UserAccount();
        bookerAccount.setTenantId(1L);
        bookerAccount.setRole(AppRole.EMPLOYEE);
        Role bookerRole = new Role();
        bookerRole.setName("Booker");
        when(userAccounts.findByUsername("booker@test")).thenReturn(Optional.of(bookerAccount));
        when(roleService.resolveRole(bookerAccount, null)).thenReturn(Optional.of(bookerRole));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.mergeBuyingParties(new PartyMergeRequest(1, 2)));
        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
    }

    @Test
    void mergeRejectsSameSourceAndTargetParty() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "admin@test", "pw", List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.previewSellingMerge(new PartyMergeRequest(5, 5)));
        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
    }

    @Test
    void mergeRejectsMissingPartyInTenant() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "admin@test", "pw", List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        BuyingParty source = new BuyingParty();
        source.setId(1);
        source.setTenantId(1L);
        source.setIsDeleted(false);
        when(buyingPartyRepository.findById(1)).thenReturn(Optional.of(source));
        SellingParty targetOtherTenant = new SellingParty();
        targetOtherTenant.setId(2);
        targetOtherTenant.setTenantId(99L);
        when(sellingPartyRepository.findById(2)).thenReturn(Optional.of(targetOtherTenant));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.previewBuyingMerge(new PartyMergeRequest(1, 2)));
        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
    }
}
