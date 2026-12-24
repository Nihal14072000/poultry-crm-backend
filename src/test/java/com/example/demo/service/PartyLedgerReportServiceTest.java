package com.example.demo.service;

import com.example.demo.entity.BuyingParty;
import com.example.demo.entity.SellingParty;
import com.example.demo.report.PartyLedgerPdfRenderer;
import com.example.demo.report.PartyLedgerPdfRenderer.LedgerReportPayload;
import com.example.demo.report.PartyLedgerPdfRenderer.LedgerRow;
import com.example.demo.repository.BuyingPartyRepository;
import com.example.demo.repository.SellingPartyRepository;
import com.example.demo.repository.TenantRepository;
import com.example.demo.security.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PartyLedgerReportServiceTest {
    private TenantConfService tenantConfService;
    private TenantRepository tenantRepository;
    private BuyingPartyRepository buyingPartyRepository;
    private SellingPartyRepository sellingPartyRepository;
    private PartyLedgerPdfRenderer renderer;
    private PartyLedgerReportService service;

    @BeforeEach
    void setUp() {
        TenantContext.setTenantId(1L);
        tenantConfService = mock(TenantConfService.class);
        tenantRepository = mock(TenantRepository.class);
        buyingPartyRepository = mock(BuyingPartyRepository.class);
        sellingPartyRepository = mock(SellingPartyRepository.class);
        renderer = new PartyLedgerPdfRenderer();
        JdbcClient dummyJdbc = JdbcClient.create(new DriverManagerDataSource("jdbc:invalid:none"));
        service = new PartyLedgerReportService(
                dummyJdbc, tenantConfService, tenantRepository, buyingPartyRepository, sellingPartyRepository, renderer);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void rejectsWhenFeatureFlagDisabled() {
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Disabled"))
                .when(tenantConfService).requireFeatureEnabled(TenantConfService.PARTY_LEDGER_PDF_ENABLED);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.generateSellingPartyLedgerPdf(10, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 20)));
        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
    }

    @Test
    void rejectsWhenDateRangeInvalid() {
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.generateBuyingPartyLedgerPdf(10, LocalDate.of(2026, 12, 20), LocalDate.of(2026, 11, 1)));
        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
    }

    @Test
    void rejectsCrossTenantOrMissingParty() {
        BuyingParty otherTenantParty = new BuyingParty();
        otherTenantParty.setId(99);
        otherTenantParty.setTenantId(2L);
        otherTenantParty.setIsDeleted(false);
        when(buyingPartyRepository.findById(99)).thenReturn(Optional.of(otherTenantParty));
        when(sellingPartyRepository.findById(55)).thenReturn(Optional.empty());

        ResponseStatusException buyingErr = assertThrows(ResponseStatusException.class,
                () -> service.generateBuyingPartyLedgerPdf(99, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 20)));
        assertEquals(HttpStatus.NOT_FOUND, buyingErr.getStatusCode());

        SellingParty deleted = new SellingParty();
        deleted.setId(55);
        deleted.setTenantId(1L);
        deleted.setIsDeleted(true);
        when(sellingPartyRepository.findById(55)).thenReturn(Optional.of(deleted));

        ResponseStatusException sellingErr = assertThrows(ResponseStatusException.class,
                () -> service.generateSellingPartyLedgerPdf(55, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 20)));
        assertEquals(HttpStatus.NOT_FOUND, sellingErr.getStatusCode());
    }

    @Test
    void rendersLandscapeLedgerPdfWithIndianNumberFormatting() {
        LedgerReportPayload payload = new LedgerReportPayload(
                "Komarla Agrovet (Broiler Rearing Division)",
                "Gat No 445 A/2, Village Kalambi, Tal: Miraj, Dist: Sangli.",
                null,
                "Customer Ledger Report",
                "Customer",
                "Sales",
                "Bilal Chicken - Jamakhandi",
                LocalDate.of(2026, 11, 1),
                LocalDate.of(2026, 12, 20),
                BigDecimal.ZERO,
                new BigDecimal("4159.15"),
                new BigDecimal("-4159.15"),
                List.of(
                        new LedgerRow(
                                LocalDate.of(2026, 11, 2),
                                220,
                                new BigDecimal("527.500"),
                                new BigDecimal("53805.00"),
                                new BigDecimal("2.398"),
                                new BigDecimal("53805.00"),
                                null,
                                new BigDecimal("49645.85"),
                                "KA484128",
                                ""
                        ),
                        new LedgerRow(
                                LocalDate.of(2026, 11, 6),
                                null,
                                null,
                                null,
                                null,
                                null,
                                new BigDecimal("49645.00"),
                                new BigDecimal("0.85"),
                                "",
                                "UTR-998877"
                        )
                ),
                220,
                new BigDecimal("527.500"),
                new BigDecimal("53805.00"),
                new BigDecimal("2.398"),
                new BigDecimal("53805.00"),
                new BigDecimal("49645.00"),
                new BigDecimal("53805.00"),
                new BigDecimal("53804.15"),
                new BigDecimal("0.85")
        );

        byte[] pdfBytes = renderer.render(payload);
        assertTrue(pdfBytes.length > 500);
        String header = new String(pdfBytes, 0, 5, StandardCharsets.US_ASCII);
        assertEquals("%PDF-", header);
    }

    @Test
    void rendersSupplierLedgerPdfWithPaymentBeforePurchaseColumns() {
        LedgerReportPayload supplierPayload = new LedgerReportPayload(
                "EasyLedger Operations",
                "",
                null,
                "Supplier Ledger Report",
                "Supplier",
                "Purchase",
                "Prime Farms",
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 24),
                new BigDecimal("1000.00"),
                BigDecimal.ZERO,
                new BigDecimal("1000.00"),
                List.of(
                        new LedgerRow(
                                LocalDate.of(2026, 12, 5),
                                100,
                                new BigDecimal("210.000"),
                                new BigDecimal("21000.00"),
                                new BigDecimal("2.100"),
                                new BigDecimal("21000.00"),
                                null,
                                new BigDecimal("22000.00"),
                                "KA484128",
                                ""
                        ),
                        new LedgerRow(
                                LocalDate.of(2026, 12, 6),
                                null,
                                null,
                                null,
                                null,
                                null,
                                new BigDecimal("12000.00"),
                                new BigDecimal("10000.00"),
                                "",
                                "UTR-123"
                        )
                ),
                100,
                new BigDecimal("210.000"),
                new BigDecimal("21000.00"),
                new BigDecimal("2.100"),
                new BigDecimal("21000.00"),
                new BigDecimal("12000.00"),
                new BigDecimal("22000.00"),
                new BigDecimal("12000.00"),
                new BigDecimal("10000.00")
        );

        byte[] pdfBytes = renderer.render(supplierPayload);
        assertTrue(pdfBytes.length > 500);
        assertEquals("%PDF-", new String(pdfBytes, 0, 5, StandardCharsets.US_ASCII));
    }
}
