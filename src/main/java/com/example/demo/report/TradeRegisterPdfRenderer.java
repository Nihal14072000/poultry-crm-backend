package com.example.demo.report;

import com.example.demo.service.TradeRegisterService.TradeRegisterRow;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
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
import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

@Component
public class TradeRegisterPdfRenderer {
    private static final int BATCH_SIZE = 250;
    private static final Color HEADER_BLUE = new Color(155, 194, 214);
    private static final Color SUMMARY_BLUE = new Color(189, 215, 230);
    private static final Color BORDER_COLOR = new Color(30, 41, 59);
    private static final Color BRAND_BLUE = new Color(29, 78, 137);
    private static final Color SUBTITLE_GREEN = new Color(22, 101, 52);

    private static final Font COMPANY_FONT = new Font(Font.HELVETICA, 10.5f, Font.BOLD, BRAND_BLUE);
    private static final Font ADDRESS_FONT = new Font(Font.HELVETICA, 8.5f, Font.NORMAL, Color.BLACK);
    private static final Font REPORT_TITLE_FONT = new Font(Font.HELVETICA, 14, Font.NORMAL, Color.BLACK);
    private static final Font FILTER_GREEN_FONT = new Font(Font.HELVETICA, 9.5f, Font.BOLD, SUBTITLE_GREEN);
    private static final Font MONOGRAM_FONT = new Font(Font.HELVETICA, 14, Font.BOLD, BRAND_BLUE);
    private static final Font COL_HEADER_FONT = new Font(Font.HELVETICA, 8.5f, Font.BOLD, Color.BLACK);
    private static final Font CELL_FONT = new Font(Font.HELVETICA, 8.5f, Font.NORMAL, Color.BLACK);
    private static final Font CELL_BOLD_FONT = new Font(Font.HELVETICA, 8.5f, Font.BOLD, Color.BLACK);
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final float[] COLUMN_WIDTHS = {11f, 25f, 13f, 10f, 12f, 13f, 16f};

    public record RegisterHeader(
            String companyName,
            String companyAddress,
            String companyLogoPath,
            String reportTitle,
            LocalDate fromDate,
            LocalDate toDate
    ) {}

    public PdfStreamSession openStream(OutputStream out, RegisterHeader header) {
        try {
            Document doc = new Document(PageSize.A4, 20, 20, 20, 20);
            PdfWriter.getInstance(doc, out);
            doc.open();

            PdfPTable banner = new PdfPTable(7);
            banner.setWidthPercentage(100);
            banner.setWidths(COLUMN_WIDTHS);
            addCompanyBannerRow(banner, header);
            addTitleBannerRow(banner, header);
            doc.add(banner);

            PdfPTable table = new PdfPTable(7);
            table.setWidthPercentage(100);
            table.setWidths(COLUMN_WIDTHS);
            table.setComplete(false);
            addColumnHeadersRow(table);
            table.setHeaderRows(1);

            return new PdfStreamSession(doc, table);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to initialize trade register PDF", ex);
        }
    }

    public static final class PdfStreamSession implements AutoCloseable {
        private final Document doc;
        private final PdfPTable table;
        private int bufferedRows = 0;
        private boolean closed = false;

        private PdfStreamSession(Document doc, PdfPTable table) {
            this.doc = doc;
            this.table = table;
        }

        public void addRow(TradeRegisterRow row) {
            String dateText = row.date() == null ? "—" : row.date().format(DATE_FMT);
            String partyText = row.partyName() == null || row.partyName().isBlank() ? "—" : row.partyName();
            String orderTypeText = row.orderType() == null || row.orderType().isBlank() ? "—" : row.orderType();
            String qtyText = row.qty() == null ? "—" : PartyLedgerPdfRenderer.formatInteger(row.qty());
            String weightText = isBroiler(row.orderType()) && row.weight() != null
                    ? PartyLedgerPdfRenderer.formatIndian(row.weight(), 2)
                    : "—";
            String rateText = row.rate() == null ? "—" : PartyLedgerPdfRenderer.formatIndian(row.rate(), 2);
            String amountText = row.amount() == null ? "—" : PartyLedgerPdfRenderer.formatIndian(row.amount(), 2);

            table.addCell(cell(dateText, Element.ALIGN_CENTER, Color.WHITE, CELL_FONT));
            table.addCell(cell(partyText, Element.ALIGN_LEFT, Color.WHITE, CELL_FONT));
            table.addCell(cell(orderTypeText, Element.ALIGN_LEFT, Color.WHITE, CELL_FONT));
            table.addCell(cell(qtyText, Element.ALIGN_RIGHT, Color.WHITE, CELL_FONT));
            table.addCell(cell(weightText, Element.ALIGN_RIGHT, Color.WHITE, CELL_FONT));
            table.addCell(cell(rateText, Element.ALIGN_RIGHT, Color.WHITE, CELL_FONT));
            table.addCell(cell(amountText, Element.ALIGN_RIGHT, Color.WHITE, CELL_BOLD_FONT));

            bufferedRows++;
            if (bufferedRows >= BATCH_SIZE) {
                flushBatch();
            }
        }

        public void finish(long totalCount, long totalQty, BigDecimal totalBroilerWeight, BigDecimal totalAmount) {
            if (closed) {
                return;
            }
            try {
                if (totalCount == 0L) {
                    PdfPCell empty = cell("No records found for the selected date range.", Element.ALIGN_CENTER, Color.WHITE, CELL_FONT);
                    empty.setColspan(7);
                    empty.setPadding(12);
                    table.addCell(empty);
                }

                PdfPCell totalLabel = cell("Total (" + totalCount + " records)", Element.ALIGN_LEFT, SUMMARY_BLUE, CELL_BOLD_FONT);
                totalLabel.setColspan(3);
                table.addCell(totalLabel);
                table.addCell(cell(formatLong(totalQty), Element.ALIGN_RIGHT, SUMMARY_BLUE, CELL_BOLD_FONT));
                table.addCell(cell(PartyLedgerPdfRenderer.formatIndian(totalBroilerWeight, 2), Element.ALIGN_RIGHT, SUMMARY_BLUE, CELL_BOLD_FONT));
                table.addCell(cell("", Element.ALIGN_RIGHT, SUMMARY_BLUE, CELL_BOLD_FONT));
                table.addCell(cell(PartyLedgerPdfRenderer.formatIndian(totalAmount, 2), Element.ALIGN_RIGHT, SUMMARY_BLUE, CELL_BOLD_FONT));

                table.setComplete(true);
                doc.add(table);
                doc.close();
                closed = true;
            } catch (DocumentException ex) {
                throw new IllegalStateException("Failed to finalize trade register PDF", ex);
            }
        }

        @Override
        public void close() {
            if (!closed && doc.isOpen()) {
                doc.close();
                closed = true;
            }
        }

        private void flushBatch() {
            try {
                doc.add(table);
                bufferedRows = 0;
            } catch (DocumentException ex) {
                throw new IllegalStateException("Failed to flush trade register PDF batch", ex);
            }
        }
    }

    private static void addCompanyBannerRow(PdfPTable table, RegisterHeader header) {
        PdfPCell logoCell = new PdfPCell();
        logoCell.setColspan(2);
        logoCell.setHorizontalAlignment(Element.ALIGN_CENTER);
        logoCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        logoCell.setPadding(8);
        logoCell.setBorderColor(BORDER_COLOR);
        logoCell.setBorderWidth(0.8f);

        Image logo = PartyLedgerPdfRenderer.tryLoadLogo(header.companyLogoPath());
        if (logo != null) {
            if (header.companyLogoPath() == null || header.companyLogoPath().isBlank()) {
                logoCell.setBackgroundColor(new Color(22, 42, 33));
            }
            logo.scaleToFit(140, 48);
            logo.setAlignment(Element.ALIGN_CENTER);
            logoCell.addElement(logo);
        } else {
            Paragraph monogram = new Paragraph(header.companyName(), MONOGRAM_FONT);
            monogram.setAlignment(Element.ALIGN_CENTER);
            logoCell.addElement(monogram);
        }
        table.addCell(logoCell);

        PdfPCell infoCell = new PdfPCell();
        infoCell.setColspan(5);
        infoCell.setBackgroundColor(HEADER_BLUE);
        infoCell.setHorizontalAlignment(Element.ALIGN_CENTER);
        infoCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        infoCell.setPadding(10);
        infoCell.setBorderColor(BORDER_COLOR);
        infoCell.setBorderWidth(0.8f);

        Paragraph company = new Paragraph(header.companyName(), COMPANY_FONT);
        company.setAlignment(Element.ALIGN_CENTER);
        company.setSpacingAfter(4);
        infoCell.addElement(company);

        if (header.companyAddress() != null && !header.companyAddress().isBlank()) {
            Paragraph addr = new Paragraph(header.companyAddress(), ADDRESS_FONT);
            addr.setAlignment(Element.ALIGN_CENTER);
            infoCell.addElement(addr);
        }
        table.addCell(infoCell);
    }

    private static void addTitleBannerRow(PdfPTable table, RegisterHeader header) {
        PdfPCell titleCell = new PdfPCell();
        titleCell.setColspan(7);
        titleCell.setBackgroundColor(HEADER_BLUE);
        titleCell.setPaddingTop(6);
        titleCell.setPaddingBottom(7);
        titleCell.setPaddingLeft(8);
        titleCell.setPaddingRight(8);
        titleCell.setBorderColor(BORDER_COLOR);
        titleCell.setBorderWidth(0.8f);

        Paragraph title = new Paragraph(header.reportTitle(), REPORT_TITLE_FONT);
        title.setAlignment(Element.ALIGN_CENTER);
        title.setSpacingAfter(4);
        titleCell.addElement(title);

        Paragraph dates = new Paragraph(
                "From Date: " + header.fromDate().format(DATE_FMT)
                        + "    To Date: " + header.toDate().format(DATE_FMT),
                FILTER_GREEN_FONT
        );
        dates.setAlignment(Element.ALIGN_CENTER);
        titleCell.addElement(dates);
        table.addCell(titleCell);
    }

    private static void addColumnHeadersRow(PdfPTable table) {
        String[] headers = {"Date", "Party", "Order Type", "Qty", "Wt", "Rate", "Amount"};
        int[] aligns = {
                Element.ALIGN_CENTER, Element.ALIGN_LEFT, Element.ALIGN_LEFT,
                Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT, Element.ALIGN_RIGHT
        };
        for (int i = 0; i < headers.length; i++) {
            PdfPCell c = cell(headers[i], aligns[i], HEADER_BLUE, COL_HEADER_FONT);
            c.setPaddingTop(5);
            c.setPaddingBottom(5);
            table.addCell(c);
        }
    }

    private static PdfPCell cell(String text, int align, Color bg, Font font) {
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

    public static boolean isBroiler(String orderType) {
        if (orderType == null) {
            return false;
        }
        String norm = orderType.trim().toLowerCase();
        return "broiler".equals(norm) || "boiler".equals(norm);
    }

    private static String formatLong(long value) {
        boolean negative = value < 0;
        String digits = Long.toString(Math.abs(value));
        int len = digits.length();
        if (len <= 3) {
            return (negative ? "-" : "") + digits;
        }
        StringBuilder sb = new StringBuilder();
        String lastThree = digits.substring(len - 3);
        String rest = digits.substring(0, len - 3);
        int restLen = rest.length();
        for (int i = 0; i < restLen; i++) {
            sb.append(rest.charAt(i));
            int remaining = restLen - 1 - i;
            if (remaining > 0 && remaining % 2 == 0) {
                sb.append(',');
            }
        }
        sb.append(',').append(lastThree);
        return (negative ? "-" : "") + sb;
    }
}
