package com.example.demo.service;

import com.example.demo.entity.Tenant;
import com.example.demo.report.MultiItemPurchaseExcelWriter;
import com.example.demo.report.MultiItemSalesExcelWriter;
import com.example.demo.report.TradeRegisterExcelWriter;
import com.example.demo.report.TradeRegisterPdfRenderer;
import com.example.demo.repository.TenantRepository;
import com.example.demo.security.TenantContext;
import com.example.demo.service.TradeRegisterService.TradeRegisterPageResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TradeRegisterServiceTest {
    private TenantConfService tenantConfService;
    private DriverManagerDataSource dataSource;
    private TradeRegisterService service;

    @BeforeEach
    void setUp() throws Exception {
        TenantContext.setTenantId(1L);
        tenantConfService = mock(TenantConfService.class);
        dataSource = new DriverManagerDataSource(
                "jdbc:h2:mem:trade-register;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "sa",
                "");
        try (Connection c = dataSource.getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE SCHEMA IF NOT EXISTS demo");
            s.execute("DROP TABLE IF EXISTS demo.vendor_delievery");
            s.execute("DROP TABLE IF EXISTS demo.party_order_relation");
            s.execute("DROP TABLE IF EXISTS demo.\"order\"");
            s.execute("DROP TABLE IF EXISTS demo.order_type");
            s.execute("DROP TABLE IF EXISTS demo.trip");
            s.execute("DROP TABLE IF EXISTS demo.selling_party");
            s.execute("DROP TABLE IF EXISTS demo.buying_party");

            s.execute("CREATE TABLE demo.selling_party (id INT PRIMARY KEY, tenant_id BIGINT, name VARCHAR(150), isdeleted BOOLEAN)");
            s.execute("CREATE TABLE demo.buying_party (id INT PRIMARY KEY, tenant_id BIGINT, name VARCHAR(150), isdeleted BOOLEAN)");
            s.execute("CREATE TABLE demo.order_type (id INT PRIMARY KEY, name VARCHAR(100))");
            s.execute("CREATE TABLE demo.trip (trip_id INT PRIMARY KEY, tenant_id BIGINT, trip_number VARCHAR(50), \"date\" DATE, status VARCHAR(50))");
            s.execute("CREATE TABLE demo.\"order\" (id INT PRIMARY KEY, tenant_id BIGINT, trip_id INT, order_type_id INT, qty INT, weight NUMERIC(10,2), rate NUMERIC(10,2), total NUMERIC(12,2), isactive BOOLEAN, isdeleted BOOLEAN, createdate TIMESTAMP)");
            s.execute("CREATE TABLE demo.party_order_relation (relation_id INT PRIMARY KEY, tenant_id BIGINT, party_id INT, order_id INT, party_type VARCHAR(50), is_active BOOLEAN, is_deleted BOOLEAN)");
            s.execute("CREATE TABLE demo.vendor_delievery (id INT PRIMARY KEY, tenant_id BIGINT, actual_order_id INT, bill_number VARCHAR(100), isdeleted BOOLEAN)");

            s.execute("INSERT INTO demo.selling_party VALUES (10, 1, 'Alpha Buyer', false)");
            s.execute("INSERT INTO demo.buying_party VALUES (20, 1, 'Prime Farm', false)");
            s.execute("INSERT INTO demo.order_type VALUES (1, 'Broiler'), (2, 'Culls')");
            s.execute("INSERT INTO demo.trip VALUES (100, 1, 'TR-0100', DATE '2026-12-20', 'Completed'), (101, 1, 'TR-0101', DATE '2026-12-22', 'Completed')");
            s.execute("INSERT INTO demo.\"order\" VALUES " +
                    "(1, 1, 100, 1, 100, 220.50, 110.00, 24255.00, true, false, TIMESTAMP '2026-12-20 10:00:00')," +
                    "(2, 1, 101, 2, 50, 90.00, 80.00, 7200.00, true, false, TIMESTAMP '2026-12-22 12:00:00')," +
                    "(3, 1, 101, 1, 80, 180.00, 105.00, 18900.00, true, false, TIMESTAMP '2026-12-22 14:00:00')," +
                    "(4, 1, 101, 1, 40, 100.00, 130.00, 13000.00, true, false, TIMESTAMP '2026-12-22 15:00:00')");
            s.execute("INSERT INTO demo.party_order_relation VALUES " +
                    "(1, 1, 10, 1, 'VENDOR_DELIVERY', true, false)," +
                    "(2, 1, 10, 2, 'VENDOR_DELIVERY', true, false)," +
                    "(3, 1, 20, 3, 'SUPPLIER_PICKUP', true, false)," +
                    "(4, 1, 10, 4, 'VENDOR_DELIVERY', true, false)");
            s.execute("INSERT INTO demo.vendor_delievery VALUES " +
                    "(1, 1, 1, '47', false)," +
                    "(2, 1, 2, '48', false)," +
                    "(3, 1, 4, '48', false)");
        }
        TenantRepository tenantRepository = mock(TenantRepository.class);
        Tenant tenant = new Tenant();
        tenant.setName("EasyLedger Poultry");
        when(tenantRepository.findById(1L)).thenReturn(Optional.of(tenant));
        service = new TradeRegisterService(
                JdbcClient.create(dataSource),
                new JdbcTemplate(dataSource),
                tenantConfService,
                tenantRepository,
                new TradeRegisterPdfRenderer(),
                new TradeRegisterExcelWriter(),
                new MultiItemSalesExcelWriter(),
                new MultiItemPurchaseExcelWriter()
        );
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void rejectsWhenLogisticsFeatureDisabled() {
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Disabled"))
                .when(tenantConfService).requireFeatureEnabled(TenantConfService.LOGISTICS_TRIPS_ENABLED);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.salesRegister(0, 10));
        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
    }

    @Test
    void returnsSalesRegisterSortedNewestCreatedFirstWithPagination() {
        TradeRegisterPageResponse page0 = service.salesRegister(0, 1);
        assertEquals(3L, page0.totalElements());
        assertEquals(3, page0.totalPages());
        assertEquals(0, new BigDecimal("44455.00").compareTo(page0.totalAmount()));
        assertEquals(1, page0.items().size());
        assertEquals("Broiler", page0.items().get(0).orderType());
        assertEquals(0, new BigDecimal("13000.00").compareTo(page0.items().get(0).amount()));

        TradeRegisterPageResponse page1 = service.salesRegister(1, 1);
        assertEquals(1, page1.items().size());
        assertEquals("Culls", page1.items().get(0).orderType());
        assertEquals("Alpha Buyer", page1.items().get(0).partyName());
        assertEquals(0, new BigDecimal("44455.00").compareTo(page1.totalAmount()));
    }

    @Test
    void returnsPurchaseRegisterRowsForBuyingParties() {
        TradeRegisterPageResponse page = service.purchaseRegister(0, 10);
        assertEquals(1L, page.totalElements());
        assertEquals(1, page.totalPages());
        assertEquals(0, new BigDecimal("18900.00").compareTo(page.totalAmount()));
        assertEquals("Prime Farm", page.items().get(0).partyName());
        assertEquals("Broiler", page.items().get(0).orderType());
        assertEquals(0, new BigDecimal("18900.00").compareTo(page.items().get(0).amount()));
    }

    @Test
    void filtersByDateRangeAndStreamsPdf() {
        TradeRegisterPageResponse filtered = service.salesRegister(
                0, 10, LocalDate.of(2026, 12, 22), LocalDate.of(2026, 12, 22));
        assertEquals(2L, filtered.totalElements());
        assertEquals("Broiler", filtered.items().get(0).orderType());

        ResponseStatusException invalidDates = assertThrows(ResponseStatusException.class,
                () -> service.streamSalesRegisterPdf(LocalDate.of(2026, 12, 25), LocalDate.of(2026, 12, 20), new ByteArrayOutputStream()));
        assertEquals(HttpStatus.BAD_REQUEST, invalidDates.getStatusCode());

        ByteArrayOutputStream pdfOut = new ByteArrayOutputStream();
        service.streamSalesRegisterPdf(LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 22), pdfOut);
        byte[] bytes = pdfOut.toByteArray();
        assertTrue(bytes.length > 500);
        assertTrue(new String(bytes, 0, 5, StandardCharsets.US_ASCII).startsWith("%PDF-"));

        ByteArrayOutputStream xlsxOut = new ByteArrayOutputStream();
        service.streamSalesRegisterExcel(LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 22), xlsxOut);
        byte[] xlsxBytes = xlsxOut.toByteArray();
        assertTrue(xlsxBytes.length > 200);
        assertEquals('P', (char) xlsxBytes[0]);
        assertEquals('K', (char) xlsxBytes[1]);
        String sheetXml = "";
        String stylesXml = "";
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(xlsxBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if ("xl/worksheets/sheet1.xml".equals(entry.getName())) {
                    sheetXml = new String(zis.readAllBytes(), StandardCharsets.UTF_8);
                } else if ("xl/styles.xml".equals(entry.getName())) {
                    stylesXml = new String(zis.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }
        assertTrue(sheetXml.contains("Sales Register"));
        assertTrue(sheetXml.contains("Alpha Buyer"));
        assertTrue(sheetXml.contains("<mergeCells"));
        assertTrue(stylesXml.contains("<borders count=\"2\">"));

        ByteArrayOutputStream multiOut = new ByteArrayOutputStream();
        service.streamMultiItemSalesExcel(LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 22), multiOut);
        byte[] multiBytes = multiOut.toByteArray();
        String multiSheetXml = "";
        boolean hasGuideSheet = false;
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(multiBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if ("xl/worksheets/sheet1.xml".equals(entry.getName())) {
                    multiSheetXml = new String(zis.readAllBytes(), StandardCharsets.UTF_8);
                } else if (entry.getName().contains("sheet2")) {
                    hasGuideSheet = true;
                }
            }
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }
        assertFalse(hasGuideSheet);
        assertTrue(multiSheetXml.contains("Sr No"));
        assertTrue(multiSheetXml.contains("Broiler Birds &amp; Feed Sale in Open Market"));
        assertTrue(multiSheetXml.contains("40 Birds"));
        assertTrue(multiSheetXml.contains("<c r=\"A2\" s=\"3\"><v>1</v></c>"));
        assertTrue(multiSheetXml.contains("<c r=\"A3\" s=\"9\"><v>2</v></c>"));
        assertTrue(multiSheetXml.contains("<c r=\"A4\" s=\"9\"><v>2</v></c>"));
        assertTrue(multiSheetXml.contains("TR-0101"));
        assertTrue(multiSheetXml.contains("SUM(I3:I4)"));
    }

    @Test
    void streamsMultiItemPurchaseExcelGroupedByTripAndParty() throws Exception {
        try (Connection c = dataSource.getConnection(); Statement s = c.createStatement()) {
            s.execute("INSERT INTO demo.order_type VALUES (3, 'FEED')");
            s.execute("INSERT INTO demo.\"order\" VALUES " +
                    "(5, 1, 101, 3, 10, 0.00, 1200.00, 12000.00, true, false, TIMESTAMP '2026-12-22 14:05:00')," +
                    "(6, 1, 100, 1, 50, 110.00, 100.00, 11000.00, true, false, TIMESTAMP '2026-12-20 09:00:00')");
            s.execute("INSERT INTO demo.party_order_relation VALUES " +
                    "(5, 1, 20, 5, 'SUPPLIER_PICKUP', true, false)," +
                    "(6, 1, 20, 6, 'SUPPLIER_PICKUP', true, false)");
        }

        ByteArrayOutputStream multiOut = new ByteArrayOutputStream();
        service.streamMultiItemPurchaseExcel(LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 22), multiOut);
        byte[] multiBytes = multiOut.toByteArray();
        String workbookXml = "";
        String sheetXml = "";
        boolean hasGuideSheet = false;
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(multiBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if ("xl/workbook.xml".equals(entry.getName())) {
                    workbookXml = new String(zis.readAllBytes(), StandardCharsets.UTF_8);
                } else if ("xl/worksheets/sheet1.xml".equals(entry.getName())) {
                    sheetXml = new String(zis.readAllBytes(), StandardCharsets.UTF_8);
                } else if (entry.getName().contains("sheet2")) {
                    hasGuideSheet = true;
                }
            }
        }
        assertFalse(hasGuideSheet);
        assertTrue(workbookXml.contains("Multi_Item_Purchase_Data"));
        assertTrue(sheetXml.contains("Purchase Ledger"));
        assertTrue(sheetXml.contains("Purchase"));
        assertTrue(sheetXml.contains("Prime Farm"));
        assertTrue(sheetXml.contains("Broiler Birds Purchase"));
        assertTrue(sheetXml.contains("FEED"));
        assertTrue(sheetXml.contains("80 Birds"));
        assertTrue(sheetXml.contains("<c r=\"A2\" s=\"3\"><v>1</v></c>"));
        assertTrue(sheetXml.contains("<c r=\"A3\" s=\"9\"><v>2</v></c>"));
        assertTrue(sheetXml.contains("<c r=\"A4\" s=\"9\"><v>2</v></c>"));
        assertTrue(sheetXml.contains("TR-0100"));
        assertTrue(sheetXml.contains("TR-0101"));
        assertTrue(sheetXml.contains("SUM(I3:I4)"));
    }
}
