package com.example.demo.report;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Component
public class TripPdfRenderer {
    private static final Color HEADER_BLUE = new Color(155, 194, 214);
    private static final Color SUMMARY_BLUE = new Color(189, 215, 230);
    private static final Color SECTION_BG = new Color(235, 243, 248);
    private static final Color BORDER_COLOR = new Color(30, 41, 59);
    private static final Color BRAND_BLUE = new Color(29, 78, 137);
    private static final Color SUBTITLE_GREEN = new Color(22, 101, 52);

    private static final Font COMPANY_FONT = new Font(Font.HELVETICA, 10.5f, Font.BOLD, BRAND_BLUE);
    private static final Font ADDRESS_FONT = new Font(Font.HELVETICA, 8.5f, Font.NORMAL, Color.BLACK);
    private static final Font REPORT_TITLE_FONT = new Font(Font.HELVETICA, 14, Font.NORMAL, Color.BLACK);
    private static final Font SUBTITLE_FONT = new Font(Font.HELVETICA, 9, Font.BOLD, SUBTITLE_GREEN);
    private static final Font MONOGRAM_FONT = new Font(Font.HELVETICA, 13, Font.BOLD, BRAND_BLUE);
    private static final Font SECTION_FONT = new Font(Font.HELVETICA, 9.5f, Font.BOLD, BRAND_BLUE);
    private static final Font COL_HEADER_FONT = new Font(Font.HELVETICA, 8, Font.BOLD, Color.BLACK);
    private static final Font CELL_FONT = new Font(Font.HELVETICA, 8, Font.NORMAL, Color.BLACK);
    private static final Font CELL_BOLD_FONT = new Font(Font.HELVETICA, 8, Font.BOLD, Color.BLACK);
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    public record PickupLine(
            String supplierName,
            String orderType,
            int qty,
            BigDecimal weight,
            BigDecimal rate,
            BigDecimal amount
    ) {}

    public record DeliveryLine(
            String customerName,
            String billNumber,
            String orderType,
            int qty,
            BigDecimal weight,
            BigDecimal rate,
            BigDecimal amount
    ) {}

    public record PaymentLine(
            String partyName,
            String paymentType,
            String method,
            String reference,
            LocalDate date,
            String status,
            BigDecimal amount
    ) {}

    public record ExpenseLine(
            LocalDate date,
            String category,
            String note,
            BigDecimal amount
    ) {}

    public record TripPdfPayload(
            String companyName,
            String companyAddress,
            String companyLogoPath,
            String tripNumber,
            LocalDate tripDate,
            String status,
            String tripType,
            String vehicleName,
            String driverName,
            String labourName,
            String supervisorName,
            String route,
            BigDecimal totalSales,
            BigDecimal totalPurchase,
            BigDecimal totalExpenses,
            BigDecimal paymentReceived,
            BigDecimal paymentDue,
            BigDecimal profit,
            List<PickupLine> pickups,
            List<DeliveryLine> deliveries,
            int loadedBirds,
            BigDecimal loadedWeight,
            int deliveredBirds,
            BigDecimal deliveredWeight,
            int mortalityBirds,
            BigDecimal mortalityWeight,
            List<PaymentLine> payments,
            List<ExpenseLine> expenses
    ) {}

    public byte[] render(TripPdfPayload payload) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4, 20, 20, 20, 20);
            PdfWriter.getInstance(doc, out);
            doc.open();

            addBanner(doc, payload);
            addAssignmentSection(doc, payload);
            addPickupsSection(doc, payload);
            addDeliveriesSection(doc, payload);
            addReconciliationSection(doc, payload);
            addPaymentsSection(doc, payload);
            addExpensesSection(doc, payload);

            doc.close();
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to render trip PDF", ex);
        }
    }

    private void addBanner(Document doc, TripPdfPayload payload) throws Exception {
        PdfPTable banner = new PdfPTable(7);
        banner.setWidthPercentage(100);
        banner.setWidths(new float[]{14f, 14f, 14f, 14f, 14f, 15f, 15f});
        banner.setSpacingAfter(8);

        PdfPCell logoCell = new PdfPCell();
        logoCell.setColspan(2);
        logoCell.setHorizontalAlignment(Element.ALIGN_CENTER);
        logoCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        logoCell.setPadding(8);
        logoCell.setBorderColor(BORDER_COLOR);
        logoCell.setBorderWidth(0.8f);

        Image logo = PartyLedgerPdfRenderer.tryLoadLogo(payload.companyLogoPath());
        if (logo != null) {
            if (payload.companyLogoPath() == null || payload.companyLogoPath().isBlank()) {
                logoCell.setBackgroundColor(new Color(22, 42, 33));
            }
            logo.scaleToFit(140, 48);
            logo.setAlignment(Element.ALIGN_CENTER);
            logoCell.addElement(logo);
        } else {
            Paragraph monogram = new Paragraph(payload.companyName(), MONOGRAM_FONT);
            monogram.setAlignment(Element.ALIGN_CENTER);
            logoCell.addElement(monogram);
        }
        banner.addCell(logoCell);

        PdfPCell infoCell = new PdfPCell();
        infoCell.setColspan(5);
        infoCell.setBackgroundColor(HEADER_BLUE);
        infoCell.setHorizontalAlignment(Element.ALIGN_CENTER);
        infoCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        infoCell.setPadding(10);
        infoCell.setBorderColor(BORDER_COLOR);
        infoCell.setBorderWidth(0.8f);

        Paragraph company = new Paragraph(payload.companyName(), COMPANY_FONT);
        company.setAlignment(Element.ALIGN_CENTER);
        company.setSpacingAfter(3);
        infoCell.addElement(company);

        if (payload.companyAddress() != null && !payload.companyAddress().isBlank()) {
            Paragraph addr = new Paragraph(payload.companyAddress(), ADDRESS_FONT);
            addr.setAlignment(Element.ALIGN_CENTER);
            infoCell.addElement(addr);
        }
        banner.addCell(infoCell);

        PdfPCell titleCell = new PdfPCell();
        titleCell.setColspan(7);
        titleCell.setBackgroundColor(HEADER_BLUE);
        titleCell.setPadding(7);
        titleCell.setBorderColor(BORDER_COLOR);
        titleCell.setBorderWidth(0.8f);

        Paragraph title = new Paragraph("Trip Summary Report — " + safe(payload.tripNumber()), REPORT_TITLE_FONT);
        title.setAlignment(Element.ALIGN_CENTER);
        title.setSpacingAfter(3);
        titleCell.addElement(title);

        String meta = "Date: " + (payload.tripDate() == null ? "—" : payload.tripDate().format(DATE_FMT))
                + "   |   Status: " + safe(payload.status())
                + "   |   Type: " + ("OPEN".equalsIgnoreCase(payload.tripType()) ? "Open Trip" : "Standard Trip");
        Paragraph sub = new Paragraph(meta, SUBTITLE_FONT);
        sub.setAlignment(Element.ALIGN_CENTER);
        titleCell.addElement(sub);
        banner.addCell(titleCell);

        doc.add(banner);
    }

    private void addAssignmentSection(Document doc, TripPdfPayload payload) throws Exception {
        PdfPTable table = new PdfPTable(4);
        table.setWidthPercentage(100);
        table.setWidths(new float[]{18f, 32f, 18f, 32f});
        table.setSpacingAfter(8);

        addSectionBanner(table, "TRIP ASSIGNMENT", 4);
        addKeyVal(table, "Vehicle", safe(payload.vehicleName()));
        addKeyVal(table, "Driver", safe(payload.driverName()));
        addKeyVal(table, "Labour", safe(payload.labourName()));
        addKeyVal(table, "Supervisor", safe(payload.supervisorName()));
        PdfPCell routeLbl = cell("Route", Element.ALIGN_LEFT, SECTION_BG, CELL_BOLD_FONT);
        PdfPCell routeVal = cell(safe(payload.route()), Element.ALIGN_LEFT, Color.WHITE, CELL_FONT);
        routeVal.setColspan(3);
        table.addCell(routeLbl);
        table.addCell(routeVal);

        doc.add(table);
    }

    private void addPickupsSection(Document doc, TripPdfPayload payload) throws Exception {
        PdfPTable table = new PdfPTable(6);
        table.setWidthPercentage(100);
        table.setWidths(new float[]{28f, 16f, 11f, 14f, 14f, 17f});
        table.setSpacingAfter(8);

        addSectionBanner(table, "ACTUAL SUPPLIER PICKUPS", 6);
        String[] headers = {"Supplier", "Order Type", "Qty", "Weight (kg)", "Rate", "Amount"};
        int[] aligns = {Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT};
        for (int i = 0; i < headers.length; i++) {
            table.addCell(cell(headers[i], aligns[i], HEADER_BLUE, COL_HEADER_FONT));
        }

        int totalQty = 0;
        BigDecimal totalWt = BigDecimal.ZERO;
        BigDecimal totalAmt = BigDecimal.ZERO;
        for (PickupLine line : payload.pickups()) {
            totalQty += line.qty();
            if (line.weight() != null) totalWt = totalWt.add(line.weight());
            if (line.amount() != null) totalAmt = totalAmt.add(line.amount());

            table.addCell(cell(safe(line.supplierName()), Element.ALIGN_LEFT, Color.WHITE, CELL_FONT));
            table.addCell(cell(safe(line.orderType()), Element.ALIGN_LEFT, Color.WHITE, CELL_FONT));
            table.addCell(cell(PartyLedgerPdfRenderer.formatInteger(line.qty()), Element.ALIGN_RIGHT, Color.WHITE, CELL_FONT));
            table.addCell(cell(formatWt(line.orderType(), line.weight()), Element.ALIGN_RIGHT, Color.WHITE, CELL_FONT));
            table.addCell(cell(formatNum(line.rate()), Element.ALIGN_RIGHT, Color.WHITE, CELL_FONT));
            table.addCell(cell(formatNum(line.amount()), Element.ALIGN_RIGHT, Color.WHITE, CELL_BOLD_FONT));
        }

        PdfPCell tot = cell("Total Pickup", Element.ALIGN_LEFT, SUMMARY_BLUE, CELL_BOLD_FONT);
        tot.setColspan(2);
        table.addCell(tot);
        table.addCell(cell(PartyLedgerPdfRenderer.formatInteger(totalQty), Element.ALIGN_RIGHT, SUMMARY_BLUE, CELL_BOLD_FONT));
        table.addCell(cell(PartyLedgerPdfRenderer.formatIndian(totalWt, 2), Element.ALIGN_RIGHT, SUMMARY_BLUE, CELL_BOLD_FONT));
        table.addCell(cell("", Element.ALIGN_RIGHT, SUMMARY_BLUE, CELL_BOLD_FONT));
        table.addCell(cell(formatMoney(totalAmt), Element.ALIGN_RIGHT, SUMMARY_BLUE, CELL_BOLD_FONT));

        doc.add(table);
    }

    private void addDeliveriesSection(Document doc, TripPdfPayload payload) throws Exception {
        PdfPTable table = new PdfPTable(7);
        table.setWidthPercentage(100);
        table.setWidths(new float[]{24f, 13f, 13f, 10f, 13f, 12f, 15f});
        table.setSpacingAfter(8);

        addSectionBanner(table, "ACTUAL VENDOR DELIVERIES", 7);
        String[] headers = {"Customer", "Bill #", "Order Type", "Qty", "Weight (kg)", "Rate", "Amount"};
        int[] aligns = {Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT};
        for (int i = 0; i < headers.length; i++) {
            table.addCell(cell(headers[i], aligns[i], HEADER_BLUE, COL_HEADER_FONT));
        }

        int totalQty = 0;
        BigDecimal totalWt = BigDecimal.ZERO;
        BigDecimal totalAmt = BigDecimal.ZERO;
        for (DeliveryLine line : payload.deliveries()) {
            totalQty += line.qty();
            if (line.weight() != null) totalWt = totalWt.add(line.weight());
            if (line.amount() != null) totalAmt = totalAmt.add(line.amount());

            table.addCell(cell(safe(line.customerName()), Element.ALIGN_LEFT, Color.WHITE, CELL_FONT));
            table.addCell(cell(safe(line.billNumber()), Element.ALIGN_LEFT, Color.WHITE, CELL_FONT));
            table.addCell(cell(safe(line.orderType()), Element.ALIGN_LEFT, Color.WHITE, CELL_FONT));
            table.addCell(cell(PartyLedgerPdfRenderer.formatInteger(line.qty()), Element.ALIGN_RIGHT, Color.WHITE, CELL_FONT));
            table.addCell(cell(formatWt(line.orderType(), line.weight()), Element.ALIGN_RIGHT, Color.WHITE, CELL_FONT));
            table.addCell(cell(formatNum(line.rate()), Element.ALIGN_RIGHT, Color.WHITE, CELL_FONT));
            table.addCell(cell(formatNum(line.amount()), Element.ALIGN_RIGHT, Color.WHITE, CELL_BOLD_FONT));
        }

        PdfPCell tot = cell("Total Sales", Element.ALIGN_LEFT, SUMMARY_BLUE, CELL_BOLD_FONT);
        tot.setColspan(3);
        table.addCell(tot);
        table.addCell(cell(PartyLedgerPdfRenderer.formatInteger(totalQty), Element.ALIGN_RIGHT, SUMMARY_BLUE, CELL_BOLD_FONT));
        table.addCell(cell(PartyLedgerPdfRenderer.formatIndian(totalWt, 2), Element.ALIGN_RIGHT, SUMMARY_BLUE, CELL_BOLD_FONT));
        table.addCell(cell("", Element.ALIGN_RIGHT, SUMMARY_BLUE, CELL_BOLD_FONT));
        table.addCell(cell(formatMoney(totalAmt), Element.ALIGN_RIGHT, SUMMARY_BLUE, CELL_BOLD_FONT));

        doc.add(table);
    }

    private void addReconciliationSection(Document doc, TripPdfPayload payload) throws Exception {
        PdfPTable table = new PdfPTable(4);
        table.setWidthPercentage(100);
        table.setWidths(new float[]{25f, 25f, 25f, 25f});
        table.setSpacingAfter(8);

        addSectionBanner(table, "RECONCILIATION & MORTALITY", 4);
        int unreconciled = payload.loadedBirds() - payload.deliveredBirds() - payload.mortalityBirds();
        BigDecimal wtDiff = payload.loadedWeight().subtract(payload.deliveredWeight());

        addKeyVal(table, "Loaded", PartyLedgerPdfRenderer.formatInteger(payload.loadedBirds()) + " birds / " + PartyLedgerPdfRenderer.formatIndian(payload.loadedWeight(), 2) + " kg");
        addKeyVal(table, "Delivered", PartyLedgerPdfRenderer.formatInteger(payload.deliveredBirds()) + " birds / " + PartyLedgerPdfRenderer.formatIndian(payload.deliveredWeight(), 2) + " kg");
        addKeyVal(table, "Mortality", PartyLedgerPdfRenderer.formatInteger(payload.mortalityBirds()) + " birds / " + PartyLedgerPdfRenderer.formatIndian(payload.mortalityWeight(), 2) + " kg");
        addKeyVal(table, "Variance", PartyLedgerPdfRenderer.formatInteger(unreconciled) + " birds / " + PartyLedgerPdfRenderer.formatIndian(wtDiff, 2) + " kg");

        doc.add(table);
    }

    private void addPaymentsSection(Document doc, TripPdfPayload payload) throws Exception {
        PdfPTable table = new PdfPTable(7);
        table.setWidthPercentage(100);
        table.setWidths(new float[]{22f, 15f, 12f, 15f, 11f, 11f, 14f});
        table.setSpacingAfter(8);

        addSectionBanner(table, "TRIP PAYMENTS", 7);
        String[] headers = {"Party", "Type", "Method", "Reference", "Date", "Status", "Amount"};
        int[] aligns = {Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_CENTER, Element.ALIGN_CENTER, Element.ALIGN_RIGHT};
        for (int i = 0; i < headers.length; i++) {
            table.addCell(cell(headers[i], aligns[i], HEADER_BLUE, COL_HEADER_FONT));
        }

        if (payload.payments().isEmpty()) {
            PdfPCell empty = cell("No payments recorded for this trip.", Element.ALIGN_CENTER, Color.WHITE, CELL_FONT);
            empty.setColspan(7);
            table.addCell(empty);
        } else {
            for (PaymentLine p : payload.payments()) {
                table.addCell(cell(safe(p.partyName()), Element.ALIGN_LEFT, Color.WHITE, CELL_FONT));
                table.addCell(cell(safe(p.paymentType()), Element.ALIGN_LEFT, Color.WHITE, CELL_FONT));
                table.addCell(cell(safe(p.method()), Element.ALIGN_LEFT, Color.WHITE, CELL_FONT));
                table.addCell(cell(safe(p.reference()), Element.ALIGN_LEFT, Color.WHITE, CELL_FONT));
                table.addCell(cell(p.date() == null ? "—" : p.date().format(DATE_FMT), Element.ALIGN_CENTER, Color.WHITE, CELL_FONT));
                table.addCell(cell(safe(p.status()), Element.ALIGN_CENTER, Color.WHITE, CELL_FONT));
                table.addCell(cell(formatNum(p.amount()), Element.ALIGN_RIGHT, Color.WHITE, CELL_BOLD_FONT));
            }
        }
        doc.add(table);
    }

    private void addExpensesSection(Document doc, TripPdfPayload payload) throws Exception {
        PdfPTable table = new PdfPTable(4);
        table.setWidthPercentage(100);
        table.setWidths(new float[]{14f, 22f, 46f, 18f});

        addSectionBanner(table, "TRIP EXPENSES", 4);
        String[] headers = {"Date", "Category", "Note", "Amount"};
        int[] aligns = {Element.ALIGN_CENTER, Element.ALIGN_LEFT, Element.ALIGN_LEFT, Element.ALIGN_RIGHT};
        for (int i = 0; i < headers.length; i++) {
            table.addCell(cell(headers[i], aligns[i], HEADER_BLUE, COL_HEADER_FONT));
        }

        if (payload.expenses().isEmpty()) {
            PdfPCell empty = cell("No expenses recorded for this trip.", Element.ALIGN_CENTER, Color.WHITE, CELL_FONT);
            empty.setColspan(4);
            table.addCell(empty);
        } else {
            BigDecimal total = BigDecimal.ZERO;
            for (ExpenseLine e : payload.expenses()) {
                if (e.amount() != null) total = total.add(e.amount());
                table.addCell(cell(e.date() == null ? "—" : e.date().format(DATE_FMT), Element.ALIGN_CENTER, Color.WHITE, CELL_FONT));
                table.addCell(cell(safe(e.category()), Element.ALIGN_LEFT, Color.WHITE, CELL_FONT));
                table.addCell(cell(safe(e.note()), Element.ALIGN_LEFT, Color.WHITE, CELL_FONT));
                table.addCell(cell(formatNum(e.amount()), Element.ALIGN_RIGHT, Color.WHITE, CELL_BOLD_FONT));
            }
            PdfPCell tot = cell("Total Expenses", Element.ALIGN_LEFT, SUMMARY_BLUE, CELL_BOLD_FONT);
            tot.setColspan(3);
            table.addCell(tot);
            table.addCell(cell(formatMoney(total), Element.ALIGN_RIGHT, SUMMARY_BLUE, CELL_BOLD_FONT));
        }
        doc.add(table);
    }

    private void addSectionBanner(PdfPTable table, String title, int colspan) {
        PdfPCell c = cell(title, Element.ALIGN_LEFT, SECTION_BG, SECTION_FONT);
        c.setColspan(colspan);
        c.setPaddingTop(5);
        c.setPaddingBottom(5);
        table.addCell(c);
    }

    private void addKeyVal(PdfPTable table, String key, String val) {
        table.addCell(cell(key, Element.ALIGN_LEFT, SECTION_BG, CELL_BOLD_FONT));
        table.addCell(cell(val, Element.ALIGN_LEFT, Color.WHITE, CELL_FONT));
    }

    private PdfPCell cell(String text, int align, Color bg, Font font) {
        PdfPCell cell = new PdfPCell(new Phrase(text == null ? "" : text, font));
        cell.setHorizontalAlignment(align);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        cell.setPaddingTop(4);
        cell.setPaddingBottom(4);
        cell.setPaddingLeft(5);
        cell.setPaddingRight(5);
        cell.setBorderColor(BORDER_COLOR);
        cell.setBorderWidth(0.6f);
        if (bg != null && !Color.WHITE.equals(bg)) {
            cell.setBackgroundColor(bg);
        }
        return cell;
    }

    private static String formatWt(String orderType, BigDecimal wt) {
        if (wt == null || !TradeRegisterPdfRenderer.isBroiler(orderType)) {
            return "—";
        }
        return PartyLedgerPdfRenderer.formatIndian(wt, 2);
    }

    private static String formatNum(BigDecimal val) {
        return val == null ? "0.00" : PartyLedgerPdfRenderer.formatIndian(val, 2);
    }

    private static String formatMoney(BigDecimal val) {
        return "Rs. " + formatNum(val);
    }

    private static String safe(String val) {
        return val == null || val.isBlank() ? "—" : val.trim();
    }
}
