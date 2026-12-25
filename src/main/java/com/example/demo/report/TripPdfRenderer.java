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
public class TripPdfRenderer extends BasePdfRenderer<TripPdfRenderer.TripPdfPayload> {
    private static final Font TITLE_FONT = new Font(Font.HELVETICA, 14, Font.NORMAL, Color.BLACK);
    private static final Font SUBTITLE_FONT = new Font(Font.HELVETICA, 9, Font.BOLD, SUBTITLE_GREEN);
    private static final Font COL_HDR_FONT = new Font(Font.HELVETICA, 8, Font.BOLD, Color.BLACK);
    private static final Font BODY_FONT = new Font(Font.HELVETICA, 8, Font.NORMAL, Color.BLACK);
    private static final Font BODY_BOLD_FONT = new Font(Font.HELVETICA, 8, Font.BOLD, Color.BLACK);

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

    @Override
    protected String reportName() {
        return "trip PDF";
    }

    @Override
    protected void writeDocument(Document doc, TripPdfPayload payload) throws Exception {
        addBanner(doc, payload);
        addAssignmentSection(doc, payload);
        addPickupsSection(doc, payload);
        addDeliveriesSection(doc, payload);
        addReconciliationSection(doc, payload);
        addPaymentsSection(doc, payload);
        addExpensesSection(doc, payload);
    }

    private void addBanner(Document doc, TripPdfPayload payload) throws Exception {
        PdfPTable banner = new PdfPTable(7);
        banner.setWidthPercentage(100);
        banner.setWidths(new float[]{14f, 14f, 14f, 14f, 14f, 15f, 15f});
        banner.setSpacingAfter(8);

        addCompanyBanner(banner, payload.companyName(), payload.companyAddress(), payload.companyLogoPath(), 2, 5, 140, 48);

        PdfPCell titleCell = new PdfPCell();
        titleCell.setColspan(7);
        titleCell.setBackgroundColor(HEADER_BLUE);
        titleCell.setPadding(7);
        titleCell.setBorderColor(BORDER_COLOR);
        titleCell.setBorderWidth(0.8f);

        Paragraph title = new Paragraph("Trip Summary Report — " + safe(payload.tripNumber()), TITLE_FONT);
        title.setAlignment(Element.ALIGN_CENTER);
        title.setSpacingAfter(3);
        titleCell.addElement(title);

        String meta = "Date: " + (payload.tripDate() == null ? "—" : payload.tripDate().format(REPORT_DATE_FMT))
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
        PdfPCell routeLbl = styledCell("Route", Element.ALIGN_LEFT, SECTION_BG, CELL_BOLD_FONT);
        PdfPCell routeVal = styledCell(safe(payload.route()), Element.ALIGN_LEFT, Color.WHITE, BODY_FONT);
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
            table.addCell(styledCell(headers[i], aligns[i], HEADER_BLUE, COL_HDR_FONT));
        }

        int totalQty = 0;
        BigDecimal totalWt = BigDecimal.ZERO;
        BigDecimal totalAmt = BigDecimal.ZERO;
        for (PickupLine line : payload.pickups()) {
            totalQty += line.qty();
            if (line.weight() != null) totalWt = totalWt.add(line.weight());
            if (line.amount() != null) totalAmt = totalAmt.add(line.amount());

            table.addCell(styledCell(safe(line.supplierName()), Element.ALIGN_LEFT, Color.WHITE, BODY_FONT));
            table.addCell(styledCell(safe(line.orderType()), Element.ALIGN_LEFT, Color.WHITE, BODY_FONT));
            table.addCell(styledCell(formatInteger(line.qty()), Element.ALIGN_RIGHT, Color.WHITE, BODY_FONT));
            table.addCell(styledCell(formatWt(line.orderType(), line.weight()), Element.ALIGN_RIGHT, Color.WHITE, BODY_FONT));
            table.addCell(styledCell(formatNum(line.rate()), Element.ALIGN_RIGHT, Color.WHITE, BODY_FONT));
            table.addCell(styledCell(formatNum(line.amount()), Element.ALIGN_RIGHT, Color.WHITE, BODY_BOLD_FONT));
        }

        PdfPCell tot = styledCell("Total Pickup", Element.ALIGN_LEFT, SUMMARY_BLUE, BODY_BOLD_FONT);
        tot.setColspan(2);
        table.addCell(tot);
        table.addCell(styledCell(formatInteger(totalQty), Element.ALIGN_RIGHT, SUMMARY_BLUE, BODY_BOLD_FONT));
        table.addCell(styledCell(formatIndian(totalWt, 2), Element.ALIGN_RIGHT, SUMMARY_BLUE, BODY_BOLD_FONT));
        table.addCell(styledCell("", Element.ALIGN_RIGHT, SUMMARY_BLUE, BODY_BOLD_FONT));
        table.addCell(styledCell(formatMoney(totalAmt), Element.ALIGN_RIGHT, SUMMARY_BLUE, BODY_BOLD_FONT));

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
            table.addCell(styledCell(headers[i], aligns[i], HEADER_BLUE, COL_HDR_FONT));
        }

        int totalQty = 0;
        BigDecimal totalWt = BigDecimal.ZERO;
        BigDecimal totalAmt = BigDecimal.ZERO;
        for (DeliveryLine line : payload.deliveries()) {
            totalQty += line.qty();
            if (line.weight() != null) totalWt = totalWt.add(line.weight());
            if (line.amount() != null) totalAmt = totalAmt.add(line.amount());

            table.addCell(styledCell(safe(line.customerName()), Element.ALIGN_LEFT, Color.WHITE, BODY_FONT));
            table.addCell(styledCell(safe(line.billNumber()), Element.ALIGN_LEFT, Color.WHITE, BODY_FONT));
            table.addCell(styledCell(safe(line.orderType()), Element.ALIGN_LEFT, Color.WHITE, BODY_FONT));
            table.addCell(styledCell(formatInteger(line.qty()), Element.ALIGN_RIGHT, Color.WHITE, BODY_FONT));
            table.addCell(styledCell(formatWt(line.orderType(), line.weight()), Element.ALIGN_RIGHT, Color.WHITE, BODY_FONT));
            table.addCell(styledCell(formatNum(line.rate()), Element.ALIGN_RIGHT, Color.WHITE, BODY_FONT));
            table.addCell(styledCell(formatNum(line.amount()), Element.ALIGN_RIGHT, Color.WHITE, BODY_BOLD_FONT));
        }

        PdfPCell tot = styledCell("Total Sales", Element.ALIGN_LEFT, SUMMARY_BLUE, BODY_BOLD_FONT);
        tot.setColspan(3);
        table.addCell(tot);
        table.addCell(styledCell(formatInteger(totalQty), Element.ALIGN_RIGHT, SUMMARY_BLUE, BODY_BOLD_FONT));
        table.addCell(styledCell(formatIndian(totalWt, 2), Element.ALIGN_RIGHT, SUMMARY_BLUE, BODY_BOLD_FONT));
        table.addCell(styledCell("", Element.ALIGN_RIGHT, SUMMARY_BLUE, BODY_BOLD_FONT));
        table.addCell(styledCell(formatMoney(totalAmt), Element.ALIGN_RIGHT, SUMMARY_BLUE, BODY_BOLD_FONT));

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

        addKeyVal(table, "Loaded", formatInteger(payload.loadedBirds()) + " birds / " + formatIndian(payload.loadedWeight(), 2) + " kg");
        addKeyVal(table, "Delivered", formatInteger(payload.deliveredBirds()) + " birds / " + formatIndian(payload.deliveredWeight(), 2) + " kg");
        addKeyVal(table, "Mortality", formatInteger(payload.mortalityBirds()) + " birds / " + formatIndian(payload.mortalityWeight(), 2) + " kg");
        addKeyVal(table, "Variance", formatInteger(unreconciled) + " birds / " + formatIndian(wtDiff, 2) + " kg");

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
            table.addCell(styledCell(headers[i], aligns[i], HEADER_BLUE, COL_HDR_FONT));
        }

        if (payload.payments().isEmpty()) {
            PdfPCell empty = styledCell("No payments recorded for this trip.", Element.ALIGN_CENTER, Color.WHITE, BODY_FONT);
            empty.setColspan(7);
            table.addCell(empty);
        } else {
            for (PaymentLine p : payload.payments()) {
                table.addCell(styledCell(safe(p.partyName()), Element.ALIGN_LEFT, Color.WHITE, BODY_FONT));
                table.addCell(styledCell(safe(p.paymentType()), Element.ALIGN_LEFT, Color.WHITE, BODY_FONT));
                table.addCell(styledCell(safe(p.method()), Element.ALIGN_LEFT, Color.WHITE, BODY_FONT));
                table.addCell(styledCell(safe(p.reference()), Element.ALIGN_LEFT, Color.WHITE, BODY_FONT));
                table.addCell(styledCell(p.date() == null ? "—" : p.date().format(REPORT_DATE_FMT), Element.ALIGN_CENTER, Color.WHITE, BODY_FONT));
                table.addCell(styledCell(safe(p.status()), Element.ALIGN_CENTER, Color.WHITE, BODY_FONT));
                table.addCell(styledCell(formatNum(p.amount()), Element.ALIGN_RIGHT, Color.WHITE, BODY_BOLD_FONT));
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
            table.addCell(styledCell(headers[i], aligns[i], HEADER_BLUE, COL_HDR_FONT));
        }

        if (payload.expenses().isEmpty()) {
            PdfPCell empty = styledCell("No expenses recorded for this trip.", Element.ALIGN_CENTER, Color.WHITE, BODY_FONT);
            empty.setColspan(4);
            table.addCell(empty);
        } else {
            BigDecimal total = BigDecimal.ZERO;
            for (ExpenseLine e : payload.expenses()) {
                if (e.amount() != null) total = total.add(e.amount());
                table.addCell(styledCell(e.date() == null ? "—" : e.date().format(REPORT_DATE_FMT), Element.ALIGN_CENTER, Color.WHITE, BODY_FONT));
                table.addCell(styledCell(safe(e.category()), Element.ALIGN_LEFT, Color.WHITE, BODY_FONT));
                table.addCell(styledCell(safe(e.note()), Element.ALIGN_LEFT, Color.WHITE, BODY_FONT));
                table.addCell(styledCell(formatNum(e.amount()), Element.ALIGN_RIGHT, Color.WHITE, BODY_BOLD_FONT));
            }
            PdfPCell tot = styledCell("Total Expenses", Element.ALIGN_LEFT, SUMMARY_BLUE, BODY_BOLD_FONT);
            tot.setColspan(3);
            table.addCell(tot);
            table.addCell(styledCell(formatMoney(total), Element.ALIGN_RIGHT, SUMMARY_BLUE, BODY_BOLD_FONT));
        }
        doc.add(table);
    }

    private static String formatWt(String orderType, BigDecimal wt) {
        if (wt == null || !isBroilerOrder(orderType)) {
            return "—";
        }
        return formatIndian(wt, 2);
    }

    private static String formatNum(BigDecimal val) {
        return val == null ? "0.00" : formatIndian(val, 2);
    }

    private static String formatMoney(BigDecimal val) {
        return "Rs. " + formatNum(val);
    }
}
