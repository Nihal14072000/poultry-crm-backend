package com.example.demo.report;

import com.lowagie.text.*;
import com.lowagie.text.pdf.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Component
public class DeliveryInvoicePdfRenderer {
    private static final Color BRAND_DARK = new Color(34, 48, 39);
    private static final Color BORDER_COLOR = new Color(90, 102, 95);
    private static final Color HEADER_BG = new Color(242, 245, 243);
    private static final Color RED_ACCENT = new Color(185, 38, 38);

    private static final Font TINY_BOLD = new Font(Font.HELVETICA, 8, Font.BOLD, BRAND_DARK);
    private static final Font BRAND_TITLE = new Font(Font.HELVETICA, 18, Font.BOLD, BRAND_DARK);
    private static final Font TAGLINE = new Font(Font.HELVETICA, 9, Font.NORMAL, BRAND_DARK);
    private static final Font BADGE = new Font(Font.HELVETICA, 10, Font.BOLD, Color.WHITE);
    private static final Font LABEL_BOLD = new Font(Font.HELVETICA, 9.5f, Font.BOLD, BRAND_DARK);
    private static final Font BILL_NO_FONT = new Font(Font.HELVETICA, 10.5f, Font.BOLD, RED_ACCENT);
    private static final Font BODY = new Font(Font.HELVETICA, 9.5f, Font.NORMAL, Color.BLACK);
    private static final Font TABLE_HEADER = new Font(Font.HELVETICA, 9, Font.BOLD, BRAND_DARK);
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd-MM-yyyy");

    public record InvoiceLine(int slNo, String particulars, int nos, BigDecimal kgs, BigDecimal amount) {}

    public record InvoicePayload(
            String orgName,
            String invoiceNumber,
            LocalDate invoiceDate,
            String partyName,
            String partyLocation,
            String partyContact,
            String supervisorName,
            List<InvoiceLine> lines,
            BigDecimal totalBillAmount,
            BigDecimal outstandingBalance,
            BigDecimal totalWithOutstanding,
            BigDecimal deduction,
            BigDecimal upiReceived,
            BigDecimal cashReceived,
            BigDecimal otherReceived,
            BigDecimal amountReceived,
            BigDecimal balanceDue
    ) {}

    public byte[] render(InvoicePayload payload) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4, 28, 28, 24, 24);
            PdfWriter.getInstance(doc, out);
            doc.open();

            PdfPTable outer = new PdfPTable(1);
            outer.setWidthPercentage(100);
            PdfPCell frame = new PdfPCell();
            frame.setBorderColor(BORDER_COLOR);
            frame.setBorderWidth(1.2f);
            frame.setPadding(10);

            frame.addElement(buildTopContactsRow());
            frame.addElement(buildBrandHeader(payload.orgName()));
            frame.addElement(buildBillMeta(payload));
            frame.addElement(buildParticularsTable(payload.lines()));
            frame.addElement(buildSummaryAndQr(payload));
            frame.addElement(buildSignatureFooter());

            outer.addCell(frame);
            doc.add(outer);
            doc.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to render delivery invoice PDF", e);
        }
    }

    private PdfPTable buildTopContactsRow() {
        PdfPTable t = new PdfPTable(3);
        t.setWidthPercentage(100);
        t.setSpacingAfter(4);
        t.addCell(plainCell("M.D. Sadiq : 7353096776", TINY_BOLD, Element.ALIGN_LEFT));
        PdfPCell badgeCell = new PdfPCell(new Phrase("INVOICE", BADGE));
        badgeCell.setBackgroundColor(BRAND_DARK);
        badgeCell.setHorizontalAlignment(Element.ALIGN_CENTER);
        badgeCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        badgeCell.setPadding(4);
        badgeCell.setBorder(Rectangle.NO_BORDER);
        t.addCell(badgeCell);
        t.addCell(plainCell("Booking : 9844335785\nRiyaz : 9448417825", TINY_BOLD, Element.ALIGN_RIGHT));
        return t;
    }

    private PdfPTable buildBrandHeader(String orgName) {
        PdfPTable t = new PdfPTable(1);
        t.setWidthPercentage(100);
        t.setSpacingAfter(8);
        String title = (orgName != null && !orgName.isBlank()) ? orgName.toUpperCase() : "BILAL TRADING ASSOCIATE";
        PdfPCell c = new PdfPCell();
        c.setBorder(Rectangle.BOTTOM);
        c.setBorderColor(BORDER_COLOR);
        c.setPaddingBottom(6);
        Paragraph p1 = new Paragraph(title, BRAND_TITLE);
        p1.setAlignment(Element.ALIGN_CENTER);
        Paragraph p2 = new Paragraph("Wholesale & Retail Broiler & Layer Birds", TAGLINE);
        p2.setAlignment(Element.ALIGN_CENTER);
        c.addElement(p1);
        c.addElement(p2);
        t.addCell(c);
        return t;
    }

    private PdfPTable buildBillMeta(InvoicePayload payload) {
        PdfPTable t = new PdfPTable(new float[]{65f, 35f});
        t.setWidthPercentage(100);
        t.setSpacingAfter(8);

        Paragraph billPara = new Paragraph();
        billPara.add(new Chunk("Bill No.  ", LABEL_BOLD));
        billPara.add(new Chunk(safe(payload.invoiceNumber()), BILL_NO_FONT));
        PdfPCell leftTop = new PdfPCell(billPara);
        leftTop.setBorder(Rectangle.NO_BORDER);
        leftTop.setPaddingBottom(4);
        t.addCell(leftTop);

        Paragraph datePara = new Paragraph();
        datePara.add(new Chunk("Date : ", LABEL_BOLD));
        datePara.add(new Chunk(payload.invoiceDate() != null ? payload.invoiceDate().format(DATE_FMT) : "—", BODY));
        PdfPCell rightTop = new PdfPCell(datePara);
        rightTop.setBorder(Rectangle.NO_BORDER);
        rightTop.setHorizontalAlignment(Element.ALIGN_RIGHT);
        rightTop.setPaddingBottom(4);
        t.addCell(rightTop);

        StringBuilder toText = new StringBuilder(safe(payload.partyName()));
        if (payload.partyContact() != null && !payload.partyContact().isBlank()) {
            toText.append("  (").append(payload.partyContact().trim()).append(")");
        }
        if (payload.partyLocation() != null && !payload.partyLocation().isBlank()) {
            toText.append(" - ").append(payload.partyLocation().trim());
        }
        Paragraph toPara = new Paragraph();
        toPara.add(new Chunk("To,  ", LABEL_BOLD));
        toPara.add(new Chunk(toText.toString(), BODY));
        PdfPCell toCell = new PdfPCell(toPara);
        toCell.setColspan(2);
        toCell.setBorder(Rectangle.BOTTOM);
        toCell.setBorderColor(BORDER_COLOR);
        toCell.setPaddingBottom(4);
        t.addCell(toCell);

        Paragraph supPara = new Paragraph();
        supPara.add(new Chunk("Sup. Name :  ", LABEL_BOLD));
        supPara.add(new Chunk(safe(payload.supervisorName()), BODY));
        PdfPCell supCell = new PdfPCell(supPara);
        supCell.setColspan(2);
        supCell.setBorder(Rectangle.BOTTOM);
        supCell.setBorderColor(BORDER_COLOR);
        supCell.setPaddingTop(4);
        supCell.setPaddingBottom(5);
        t.addCell(supCell);

        return t;
    }

    private PdfPTable buildParticularsTable(List<InvoiceLine> lines) {
        PdfPTable t = new PdfPTable(new float[]{8f, 38f, 13f, 15f, 18f, 8f});
        t.setWidthPercentage(100);
        t.setSpacingAfter(8);

        t.addCell(headerCell("Sl.\nNo.", 2));
        t.addCell(headerCell("Particulars", 2));
        PdfPCell qtyHeader = new PdfPCell(new Phrase("Qty.", TABLE_HEADER));
        qtyHeader.setColspan(2);
        qtyHeader.setHorizontalAlignment(Element.ALIGN_CENTER);
        qtyHeader.setBackgroundColor(HEADER_BG);
        qtyHeader.setBorderColor(BORDER_COLOR);
        qtyHeader.setPadding(4);
        t.addCell(qtyHeader);

        PdfPCell amtHeader = new PdfPCell(new Phrase("Amount", TABLE_HEADER));
        amtHeader.setColspan(2);
        amtHeader.setHorizontalAlignment(Element.ALIGN_CENTER);
        amtHeader.setBackgroundColor(HEADER_BG);
        amtHeader.setBorderColor(BORDER_COLOR);
        amtHeader.setPadding(4);
        t.addCell(amtHeader);

        t.addCell(subHeaderCell("No's"));
        t.addCell(subHeaderCell("kg's"));
        t.addCell(subHeaderCell("Rs."));
        t.addCell(subHeaderCell("Ps"));

        int minRows = Math.max(7, lines.size());
        for (int i = 0; i < minRows; i++) {
            if (i < lines.size()) {
                InvoiceLine line = lines.get(i);
                BigDecimal scaled = safeMoney(line.amount());
                long rupees = scaled.longValue();
                int paise = scaled.remainder(BigDecimal.ONE).movePointRight(2).abs().intValue();
                t.addCell(gridCell(String.valueOf(line.slNo()), Element.ALIGN_CENTER));
                t.addCell(gridCell(line.particulars(), Element.ALIGN_LEFT));
                t.addCell(gridCell(String.valueOf(line.nos()), Element.ALIGN_RIGHT));
                t.addCell(gridCell(formatWeight(line.kgs()), Element.ALIGN_RIGHT));
                t.addCell(gridCell(String.valueOf(rupees), Element.ALIGN_RIGHT));
                t.addCell(gridCell(String.format("%02d", paise), Element.ALIGN_CENTER));
            } else {
                t.addCell(gridCell(String.valueOf(i + 1), Element.ALIGN_CENTER));
                t.addCell(gridCell(" ", Element.ALIGN_LEFT));
                t.addCell(gridCell(" ", Element.ALIGN_RIGHT));
                t.addCell(gridCell(" ", Element.ALIGN_RIGHT));
                t.addCell(gridCell(" ", Element.ALIGN_RIGHT));
                t.addCell(gridCell(" ", Element.ALIGN_CENTER));
            }
        }
        return t;
    }

    private PdfPTable buildSummaryAndQr(InvoicePayload payload) {
        PdfPTable t = new PdfPTable(new float[]{36f, 64f});
        t.setWidthPercentage(100);
        t.setSpacingAfter(14);

        PdfPCell qrCell = new PdfPCell();
        qrCell.setBorderColor(BORDER_COLOR);
        qrCell.setPadding(6);
        qrCell.setHorizontalAlignment(Element.ALIGN_CENTER);
        qrCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        try {
            ClassPathResource res = new ClassPathResource("images/payment-qr.jpg");
            Image qr = Image.getInstance(res.getContentAsByteArray());
            qr.scaleToFit(120, 120);
            qr.setAlignment(Element.ALIGN_CENTER);
            qrCell.addElement(qr);
        } catch (Exception ignored) {
            Paragraph fallback = new Paragraph("UPI QR\n7353096776.eazypay@icici", TINY_BOLD);
            fallback.setAlignment(Element.ALIGN_CENTER);
            qrCell.addElement(fallback);
        }
        t.addCell(qrCell);

        PdfPTable totals = new PdfPTable(new float[]{58f, 30f, 12f});
        totals.setWidthPercentage(100);
        addSummaryRow(totals, "Total Bill Amount", payload.totalBillAmount(), true);
        addSummaryRow(totals, "Outstanding Balance", payload.outstandingBalance(), false);
        addSummaryRow(totals, "Any Deduction", payload.deduction(), false);
        addSummaryRow(totals, "UPI Received", payload.upiReceived(), false);
        addSummaryRow(totals, "Cash Received", payload.cashReceived(), false);
        if (payload.otherReceived() != null && payload.otherReceived().compareTo(BigDecimal.ZERO) > 0) {
            addSummaryRow(totals, "Other Received", payload.otherReceived(), false);
        }
        addSummaryRow(totals, "BALANCE DUE", payload.balanceDue(), true);

        PdfPCell totalsCell = new PdfPCell(totals);
        totalsCell.setBorder(Rectangle.NO_BORDER);
        totalsCell.setPadding(0);
        t.addCell(totalsCell);

        return t;
    }

    private void addSummaryRow(PdfPTable t, String label, BigDecimal value, boolean bold) {
        BigDecimal scaled = safeMoney(value);
        long rupees = scaled.longValue();
        int paise = scaled.remainder(BigDecimal.ONE).movePointRight(2).abs().intValue();
        Font f = bold ? LABEL_BOLD : BODY;

        PdfPCell lCell = new PdfPCell(new Phrase(label, f));
        lCell.setBorderColor(BORDER_COLOR);
        lCell.setPadding(5);
        t.addCell(lCell);

        PdfPCell rCell = new PdfPCell(new Phrase(String.valueOf(rupees), f));
        rCell.setBorderColor(BORDER_COLOR);
        rCell.setHorizontalAlignment(Element.ALIGN_RIGHT);
        rCell.setPadding(5);
        t.addCell(rCell);

        PdfPCell pCell = new PdfPCell(new Phrase(String.format("%02d", paise), f));
        pCell.setBorderColor(BORDER_COLOR);
        pCell.setHorizontalAlignment(Element.ALIGN_CENTER);
        pCell.setPadding(5);
        t.addCell(pCell);
    }

    private PdfPTable buildSignatureFooter() {
        PdfPTable t = new PdfPTable(2);
        t.setWidthPercentage(100);
        t.addCell(plainCell("Customer Signature", LABEL_BOLD, Element.ALIGN_LEFT));
        t.addCell(plainCell("Supervisor Signature", LABEL_BOLD, Element.ALIGN_RIGHT));
        return t;
    }

    private PdfPCell plainCell(String text, Font font, int align) {
        PdfPCell c = new PdfPCell(new Phrase(text, font));
        c.setBorder(Rectangle.NO_BORDER);
        c.setHorizontalAlignment(align);
        c.setPadding(2);
        return c;
    }

    private PdfPCell headerCell(String text, int rowspan) {
        PdfPCell c = new PdfPCell(new Phrase(text, TABLE_HEADER));
        c.setRowspan(rowspan);
        c.setHorizontalAlignment(Element.ALIGN_CENTER);
        c.setVerticalAlignment(Element.ALIGN_MIDDLE);
        c.setBackgroundColor(HEADER_BG);
        c.setBorderColor(BORDER_COLOR);
        c.setPadding(4);
        return c;
    }

    private PdfPCell subHeaderCell(String text) {
        PdfPCell c = new PdfPCell(new Phrase(text, TABLE_HEADER));
        c.setHorizontalAlignment(Element.ALIGN_CENTER);
        c.setBackgroundColor(HEADER_BG);
        c.setBorderColor(BORDER_COLOR);
        c.setPadding(4);
        return c;
    }

    private PdfPCell gridCell(String text, int align) {
        PdfPCell c = new PdfPCell(new Phrase(text, BODY));
        c.setHorizontalAlignment(align);
        c.setBorderColor(BORDER_COLOR);
        c.setPadding(4.5f);
        return c;
    }

    private BigDecimal safeMoney(BigDecimal val) {
        return val == null ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP) : val.setScale(2, RoundingMode.HALF_UP);
    }

    private String formatWeight(BigDecimal w) {
        if (w == null) return "0.00";
        return w.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private String safe(String s) {
        return (s == null || s.isBlank()) ? "—" : s.trim();
    }
}
