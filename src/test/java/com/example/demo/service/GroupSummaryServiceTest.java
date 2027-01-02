package com.example.demo.service;

import com.example.demo.entity.AppRole;
import com.example.demo.entity.Tenant;
import com.example.demo.entity.UserAccount;
import com.example.demo.report.GroupSummaryExcelWriter;
import com.example.demo.repository.EmployeeRepository;
import com.example.demo.repository.TenantRepository;
import com.example.demo.repository.UserAccountRepository;
import com.example.demo.security.TenantContext;
import com.example.demo.service.GroupSummaryService.GroupSummaryPageResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GroupSummaryServiceTest {
    private JdbcClient jdbc;
    private TenantConfService tenantConfService;
    private TenantRepository tenantRepository;
    private UserAccountRepository userAccounts;
    private GroupSummaryService service;

    @BeforeEach
    void setUp() {
        TenantContext.setTenantId(1L);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("admin", "pw", List.of()));

        DriverManagerDataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:group-summary-test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
        ds.setDriverClassName("org.h2.Driver");
        jdbc = JdbcClient.create(ds);

        jdbc.sql("create schema if not exists demo").update();
        jdbc.sql("drop table if exists demo.party_order_relation").update();
        jdbc.sql("drop table if exists demo.payment").update();
        jdbc.sql("drop table if exists demo.\"order\"").update();
        jdbc.sql("drop table if exists demo.trip").update();
        jdbc.sql("drop table if exists demo.selling_party").update();
        jdbc.sql("drop table if exists demo.buying_party").update();

        jdbc.sql("""
                create table demo.selling_party (
                    id int primary key,
                    tenant_id bigint,
                    name varchar(150),
                    outstanding int,
                    isactive boolean,
                    isdeleted boolean
                )
                """).update();
        jdbc.sql("""
                create table demo.buying_party (
                    id int primary key,
                    tenant_id bigint,
                    name varchar(150),
                    outstanding int,
                    isactive boolean,
                    isdeleted boolean
                )
                """).update();
        jdbc.sql("""
                create table demo.trip (
                    trip_id int primary key,
                    tenant_id bigint,
                    "date" date,
                    status varchar(50)
                )
                """).update();
        jdbc.sql("""
                create table demo."order" (
                    id int primary key,
                    tenant_id bigint,
                    trip_id int,
                    weight decimal(10,2),
                    rate decimal(10,2),
                    total decimal(12,2),
                    isactive boolean,
                    isdeleted boolean,
                    createdate timestamp
                )
                """).update();
        jdbc.sql("""
                create table demo.party_order_relation (
                    relation_id int primary key,
                    tenant_id bigint,
                    party_id int,
                    order_id int,
                    party_type varchar(40),
                    is_active boolean,
                    is_deleted boolean
                )
                """).update();
        jdbc.sql("""
                create table demo.payment (
                    payment_id int primary key,
                    tenant_id bigint,
                    selling_party_id int,
                    buying_party_id int,
                    amount decimal(12,2),
                    status varchar(30),
                    payment_date date,
                    create_date timestamp,
                    isactive boolean,
                    isdeleted boolean
                )
                """).update();

        tenantConfService = mock(TenantConfService.class);
        tenantRepository = mock(TenantRepository.class);
        userAccounts = mock(UserAccountRepository.class);

        UserAccount admin = new UserAccount();
        admin.setId(1);
        admin.setTenantId(1L);
        admin.setUsername("admin");
        admin.setRole(AppRole.ADMIN);
        when(userAccounts.findByUsername("admin")).thenReturn(Optional.of(admin));

        Tenant tenant = new Tenant();
        tenant.setName("Bilal Chicken Centre");
        when(tenantRepository.findById(1L)).thenReturn(Optional.of(tenant));

        service = new GroupSummaryService(
                jdbc,
                tenantConfService,
                tenantRepository,
                userAccounts,
                mock(EmployeeRepository.class),
                mock(RoleService.class),
                new GroupSummaryExcelWriter()
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    @Test
    void computesDebtorsWithZeroBalancesPaginationAndGrandTotal() {
        jdbc.sql("insert into demo.selling_party values (1, 1, 'Alpha Poultry', 1000, true, false)").update();
        jdbc.sql("insert into demo.selling_party values (2, 1, 'Beta Zero', 0, true, false)").update();
        jdbc.sql("insert into demo.selling_party values (3, 1, 'Other Tenant', 5000, true, false)").update();
        jdbc.sql("update demo.selling_party set tenant_id = 2 where id = 3").update();

        jdbc.sql("insert into demo.trip values (10, 1, date '2026-03-15', 'Completed')").update();
        jdbc.sql("insert into demo.trip values (11, 1, date '2026-04-10', 'Completed')").update();
        jdbc.sql("insert into demo.\"order\" values (100, 1, 10, 10.00, 50.00, 500.00, true, false, timestamp '2026-03-15 10:00:00')").update();
        jdbc.sql("insert into demo.\"order\" values (101, 1, 11, 20.00, 100.00, 2000.00, true, false, timestamp '2026-04-10 10:00:00')").update();
        jdbc.sql("insert into demo.party_order_relation values (1, 1, 1, 100, 'VENDOR_DELIVERY', true, false)").update();
        jdbc.sql("insert into demo.party_order_relation values (2, 1, 1, 101, 'VENDOR_DELIVERY', true, false)").update();

        jdbc.sql("insert into demo.payment values (200, 1, 1, null, 200.00, 'COMPLETED', date '2026-03-20', timestamp '2026-03-20 12:00:00', true, false)").update();
        jdbc.sql("insert into demo.payment values (201, 1, 1, null, 800.00, 'COMPLETED', date '2026-04-15', timestamp '2026-04-15 12:00:00', true, false)").update();

        GroupSummaryPageResponse page0 = service.getGroupSummary(
                "DEBTORS",
                LocalDate.of(2026, 4, 1),
                LocalDate.of(2026, 4, 30),
                "",
                0,
                1
        );

        assertEquals(2L, page0.totalElements());
        assertEquals(2, page0.totalPages());
        assertEquals(1, page0.items().size());
        assertEquals("Alpha Poultry", page0.items().get(0).partyName());
        assertEquals(new BigDecimal("1300.00"), page0.items().get(0).openingBalance());
        assertEquals(new BigDecimal("2000.00"), page0.items().get(0).debit());
        assertEquals(new BigDecimal("800.00"), page0.items().get(0).credit());
        assertEquals(new BigDecimal("2500.00"), page0.items().get(0).closingBalance());
        assertEquals(new BigDecimal("1200.00"), page0.items().get(0).highLowBalance());

        // Grand total spans all matching parties (including page 1 zero-balance Beta Zero)
        assertEquals(new BigDecimal("1300.00"), page0.grandTotal().openingBalance());
        assertEquals(new BigDecimal("2500.00"), page0.grandTotal().closingBalance());
        assertEquals(new BigDecimal("1200.00"), page0.grandTotal().highLowBalance());

        GroupSummaryPageResponse page1 = service.getGroupSummary(
                "DEBTORS",
                LocalDate.of(2026, 4, 1),
                LocalDate.of(2026, 4, 30),
                "",
                1,
                1
        );
        assertEquals("Beta Zero", page1.items().get(0).partyName());
        assertEquals(new BigDecimal("0.00"), page1.items().get(0).openingBalance());
        assertEquals(new BigDecimal("0.00"), page1.items().get(0).closingBalance());
        assertEquals(new BigDecimal("0.00"), page1.items().get(0).highLowBalance());
    }

    @Test
    void computesCreditorsAndExportsXlsx() throws Exception {
        jdbc.sql("insert into demo.buying_party values (5, 1, 'Farm A', 3000, true, false)").update();
        jdbc.sql("insert into demo.trip values (12, 1, date '2026-04-12', 'Completed')").update();
        jdbc.sql("insert into demo.\"order\" values (102, 1, 12, 50.00, 90.00, 4500.00, true, false, timestamp '2026-04-12 09:00:00')").update();
        jdbc.sql("insert into demo.party_order_relation values (3, 1, 5, 102, 'SUPPLIER_PICKUP', true, false)").update();
        jdbc.sql("insert into demo.payment values (202, 1, null, 5, 2500.00, 'COMPLETED', date '2026-04-18', timestamp '2026-04-18 11:00:00', true, false)").update();

        GroupSummaryPageResponse creditors = service.getGroupSummary(
                "CREDITORS",
                LocalDate.of(2026, 4, 1),
                LocalDate.of(2026, 4, 30),
                "",
                0,
                25
        );

        assertEquals(1, creditors.items().size());
        // Payable balances are negative (Cr) so Opening + Debit - Credit = Closing holds uniformly
        assertEquals(new BigDecimal("-3000.00"), creditors.items().get(0).openingBalance());
        assertEquals(new BigDecimal("2500.00"), creditors.items().get(0).debit());
        assertEquals(new BigDecimal("4500.00"), creditors.items().get(0).credit());
        assertEquals(new BigDecimal("-5000.00"), creditors.items().get(0).closingBalance());
        assertEquals(new BigDecimal("-2000.00"), creditors.items().get(0).highLowBalance());

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.streamGroupSummaryExcel(
                "CREDITORS",
                LocalDate.of(2026, 4, 1),
                LocalDate.of(2026, 4, 30),
                "",
                out
        );
        Map<String, String> entries = readZipEntries(out.toByteArray());
        assertTrue(entries.containsKey("xl/worksheets/sheet1.xml"));
        assertTrue(entries.get("xl/styles.xml").contains("Dr"));
        assertTrue(entries.get("xl/worksheets/sheet1.xml").contains("Farm A"));
        assertTrue(entries.get("xl/worksheets/sheet1.xml").contains("High/Low Balance"));
        assertTrue(entries.get("xl/worksheets/sheet1.xml").contains("Grand Total (1 parties)"));
    }

    @Test
    void rejectsNonAdminAndInvalidDates() {
        UserAccount nonAdmin = new UserAccount();
        nonAdmin.setId(2);
        nonAdmin.setTenantId(1L);
        nonAdmin.setUsername("acct");
        nonAdmin.setRole(AppRole.EMPLOYEE);
        when(userAccounts.findByUsername("acct")).thenReturn(Optional.of(nonAdmin));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("acct", "pw", List.of()));

        ResponseStatusException forbidden = assertThrows(ResponseStatusException.class, () ->
                service.getGroupSummary("DEBTORS", LocalDate.of(2026, 4, 1), LocalDate.of(2026, 4, 30), "", 0, 25));
        assertEquals(HttpStatus.FORBIDDEN, forbidden.getStatusCode());

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("admin", "pw", List.of()));
        ResponseStatusException badDates = assertThrows(ResponseStatusException.class, () ->
                service.getGroupSummary("DEBTORS", LocalDate.of(2026, 5, 1), LocalDate.of(2026, 4, 30), "", 0, 25));
        assertEquals(HttpStatus.BAD_REQUEST, badDates.getStatusCode());
    }

    private static Map<String, String> readZipEntries(byte[] bytes) throws Exception {
        Map<String, String> map = new HashMap<>();
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zin.getNextEntry()) != null) {
                map.put(entry.getName(), new String(zin.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return map;
    }
}
