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
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Component
public class PartyLedgerPdfRenderer {
    private static final Color HEADER_BLUE = new Color(155, 194, 214);
    private static final Color SUMMARY_BLUE = new Color(189, 215, 230);
    private static final Color BORDER_COLOR = new Color(30, 41, 59);
    private static final Color BRAND_BLUE = new Color(29, 78, 137);
    private static final Color SUBTITLE_GREEN = new Color(22, 101, 52);

    private static final Font COMPANY_FONT = new Font(Font.HELVETICA, 10.5f, Font.BOLD, BRAND_BLUE);
    private static final Font ADDRESS_FONT = new Font(Font.HELVETICA, 8.5f, Font.NORMAL, Color.BLACK);
    private static final Font REPORT_TITLE_FONT = new Font(Font.HELVETICA, 15, Font.NORMAL, Color.BLACK);
    private static final Font FILTER_GREEN_FONT = new Font(Font.HELVETICA, 9.5f, Font.BOLD, SUBTITLE_GREEN);
    private static final Font MONOGRAM_FONT = new Font(Font.HELVETICA, 14, Font.BOLD, BRAND_BLUE);
    private static final Font COL_HEADER_FONT = new Font(Font.HELVETICA, 8.5f, Font.BOLD, Color.BLACK);
    private static final Font CELL_FONT = new Font(Font.HELVETICA, 8.5f, Font.NORMAL, Color.BLACK);
    private static final Font CELL_BOLD_FONT = new Font(Font.HELVETICA, 8.5f, Font.BOLD, Color.BLACK);
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    public record LedgerRow(
            LocalDate date,
            Integer birds,
            BigDecimal quantity,
            BigDecimal itemAmount,
            BigDecimal avgWeight,
            BigDecimal debit,
            BigDecimal credit,
            BigDecimal balance,
            String vehicleNo,
            String paymentReference
    ) {}

    public record LedgerReportPayload(
            String companyName,
            String companyAddress,
            String companyLogoPath,
            String reportTitle,
            String partyLabel,
            String debitColumnLabel,
            String partyDisplay,
            LocalDate fromDate,
            LocalDate toDate,
            BigDecimal previousDebit,
            BigDecimal previousCredit,
            BigDecimal previousBalance,
            List<LedgerRow> rows,
            int totalBirds,
            BigDecimal totalQuantity,
            BigDecimal totalItemAmount,
            BigDecimal weightedAvgWeight,
            BigDecimal periodDebit,
            BigDecimal periodCredit,
            BigDecimal closingDebit,
            BigDecimal closingCredit,
            BigDecimal outstanding
    ) {}

    public byte[] render(LedgerReportPayload payload) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4.rotate(), 20, 20, 20, 20);
            PdfWriter.getInstance(doc, out);
            doc.open();

            PdfPTable table = new PdfPTable(10);
            table.setWidthPercentage(100);
            table.setWidths(new float[]{9f, 6.5f, 9f, 10.5f, 8f, 10.5f, 10.5f, 11f, 12f, 13f});

            addCompanyBannerRow(table, payload);
            addTitleBannerRow(table, payload);
            addColumnHeadersRow(table, payload);
            table.setHeaderRows(3);

            boolean swapCols = isSupplierReport(payload);
            addPreviousBalanceRow(table, payload, swapCols);
            for (LedgerRow row : payload.rows()) {
                addDataRow(table, row, swapCols);
            }
            addPeriodTotalsRow(table, payload, swapCols);
            addClosingTotalRow(table, payload, swapCols);
            addOutstandingRow(table, payload, swapCols);

            doc.add(table);
            doc.close();
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to render party ledger PDF", ex);
        }
    }

    private void addCompanyBannerRow(PdfPTable table, LedgerReportPayload payload) {
        PdfPCell logoCell = new PdfPCell();
        logoCell.setColspan(3);
        logoCell.setHorizontalAlignment(Element.ALIGN_CENTER);
        logoCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        logoCell.setPadding(8);
        logoCell.setBorderColor(BORDER_COLOR);
        logoCell.setBorderWidth(0.8f);

        Image logo = tryLoadLogo(payload.companyLogoPath());
        if (logo != null) {
            if (payload.companyLogoPath() == null || payload.companyLogoPath().isBlank()) {
                logoCell.setBackgroundColor(new Color(22, 42, 33));
            }
            logo.scaleToFit(170, 56);
            logo.setAlignment(Element.ALIGN_CENTER);
            logoCell.addElement(logo);
        } else {
            Paragraph monogram = new Paragraph(payload.companyName(), MONOGRAM_FONT);
            monogram.setAlignment(Element.ALIGN_CENTER);
            logoCell.addElement(monogram);
        }
        table.addCell(logoCell);

        PdfPCell infoCell = new PdfPCell();
        infoCell.setColspan(7);
        infoCell.setBackgroundColor(HEADER_BLUE);
        infoCell.setHorizontalAlignment(Element.ALIGN_CENTER);
        infoCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        infoCell.setPadding(10);
        infoCell.setBorderColor(BORDER_COLOR);
        infoCell.setBorderWidth(0.8f);

        Paragraph company = new Paragraph(payload.companyName(), COMPANY_FONT);
        company.setAlignment(Element.ALIGN_CENTER);
        company.setSpacingAfter(4);
        infoCell.addElement(company);

        if (payload.companyAddress() != null && !payload.companyAddress().isBlank()) {
            Paragraph addr = new Paragraph(payload.companyAddress(), ADDRESS_FONT);
            addr.setAlignment(Element.ALIGN_CENTER);
            infoCell.addElement(addr);
        }
        table.addCell(infoCell);
    }

    private void addTitleBannerRow(PdfPTable table, LedgerReportPayload payload) {
        PdfPCell titleCell = new PdfPCell();
        titleCell.setColspan(10);
        titleCell.setBackgroundColor(HEADER_BLUE);
        titleCell.setPaddingTop(6);
        titleCell.setPaddingBottom(7);
        titleCell.setPaddingLeft(8);
        titleCell.setPaddingRight(8);
        titleCell.setBorderColor(BORDER_COLOR);
        titleCell.setBorderWidth(0.8f);

        Paragraph title = new Paragraph(payload.reportTitle(), REPORT_TITLE_FONT);
        title.setAlignment(Element.ALIGN_CENTER);
        title.setSpacingAfter(4);
        titleCell.addElement(title);

        Paragraph dates = new Paragraph(
                "From Date: " + payload.fromDate().format(DATE_FMT)
                        + "    To Date: " + payload.toDate().format(DATE_FMT),
                FILTER_GREEN_FONT);
        dates.setAlignment(Element.ALIGN_CENTER);
        dates.setSpacingAfter(3);
        titleCell.addElement(dates);

        Paragraph party = new Paragraph(payload.partyLabel() + ": " + payload.partyDisplay(), FILTER_GREEN_FONT);
        party.setAlignment(Element.ALIGN_CENTER);
        titleCell.addElement(party);

        table.addCell(titleCell);
    }

    private void addColumnHeadersRow(PdfPTable table, LedgerReportPayload payload) {
        boolean swap = isSupplierReport(payload);
        String col6 = swap ? "Payment" : payload.debitColumnLabel();
        String col7 = swap ? payload.debitColumnLabel() : "Payment";
        String[] headers = {
                "Date", "Birds", "Quantity", "Item Amount", "Avg Weight",
                col6, col7, "Balance", "Vehicle No.", "Payment Reference"
        };
        for (String h : headers) {
            PdfPCell cell = new PdfPCell(new Phrase(h, COL_HEADER_FONT));
            cell.setBackgroundColor(HEADER_BLUE);
            cell.setHorizontalAlignment(Element.ALIGN_CENTER);
            cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            cell.setPadding(5);
            cell.setBorderColor(BORDER_COLOR);
            cell.setBorderWidth(0.8f);
            table.addCell(cell);
        }
    }

    private void addPreviousBalanceRow(PdfPTable table, LedgerReportPayload payload, boolean swap) {
        PdfPCell labelCell = styledCell("Previous Balance", CELL_BOLD_FONT, Element.ALIGN_CENTER, Color.WHITE);
        labelCell.setColspan(5);
        table.addCell(labelCell);

        String prevDrText = payload.previousDebit().compareTo(BigDecimal.ZERO) > 0
                ? formatIndian(payload.previousDebit(), 2)
                : "";
        String prevCrText = payload.previousCredit().compareTo(BigDecimal.ZERO) > 0
                ? formatIndian(payload.previousCredit(), 2)
                : "";
        table.addCell(styledCell(swap ? prevCrText : prevDrText, CELL_BOLD_FONT, Element.ALIGN_RIGHT, Color.WHITE));
        table.addCell(styledCell(swap ? prevDrText : prevCrText, CELL_BOLD_FONT, Element.ALIGN_RIGHT, Color.WHITE));
        table.addCell(styledCell(formatIndian(payload.previousBalance(), 2), CELL_BOLD_FONT, Element.ALIGN_RIGHT, Color.WHITE));
        table.addCell(styledCell("", CELL_FONT, Element.ALIGN_LEFT, Color.WHITE));
        table.addCell(styledCell("", CELL_FONT, Element.ALIGN_LEFT, Color.WHITE));
    }

    private void addDataRow(PdfPTable table, LedgerRow row, boolean swap) {
        table.addCell(styledCell(row.date() != null ? row.date().format(DATE_FMT) : "", CELL_FONT, Element.ALIGN_LEFT, Color.WHITE));
        table.addCell(styledCell(row.birds() != null ? formatInteger(row.birds()) : "", CELL_FONT, Element.ALIGN_RIGHT, Color.WHITE));
        table.addCell(styledCell(row.quantity() != null ? formatIndian(row.quantity(), 3) : "", CELL_FONT, Element.ALIGN_RIGHT, Color.WHITE));
        table.addCell(styledCell(row.itemAmount() != null ? formatIndian(row.itemAmount(), 2) : "", CELL_FONT, Element.ALIGN_RIGHT, Color.WHITE));
        table.addCell(styledCell(row.avgWeight() != null ? formatIndian(row.avgWeight(), 3) : "", CELL_FONT, Element.ALIGN_RIGHT, Color.WHITE));
        String debitText = row.debit() != null ? formatIndian(row.debit(), 2) : "";
        String creditText = row.credit() != null ? formatIndian(row.credit(), 2) : "";
        table.addCell(styledCell(swap ? creditText : debitText, CELL_FONT, Element.ALIGN_RIGHT, Color.WHITE));
        table.addCell(styledCell(swap ? debitText : creditText, CELL_FONT, Element.ALIGN_RIGHT, Color.WHITE));
        table.addCell(styledCell(formatIndian(row.balance(), 2), CELL_FONT, Element.ALIGN_RIGHT, Color.WHITE));
        table.addCell(styledCell(row.vehicleNo() != null ? row.vehicleNo() : "", CELL_FONT, Element.ALIGN_LEFT, Color.WHITE));
        table.addCell(styledCell(row.paymentReference() != null ? row.paymentReference() : "", CELL_FONT, Element.ALIGN_LEFT, Color.WHITE));
    }

    private void addPeriodTotalsRow(PdfPTable table, LedgerReportPayload payload, boolean swap) {
        table.addCell(styledCell("", CELL_BOLD_FONT, Element.ALIGN_LEFT, SUMMARY_BLUE));
        table.addCell(styledCell(formatInteger(payload.totalBirds()), CELL_BOLD_FONT, Element.ALIGN_RIGHT, SUMMARY_BLUE));
        table.addCell(styledCell(formatIndian(payload.totalQuantity(), 3), CELL_BOLD_FONT, Element.ALIGN_RIGHT, SUMMARY_BLUE));
        table.addCell(styledCell(formatIndian(payload.totalItemAmount(), 2), CELL_BOLD_FONT, Element.ALIGN_RIGHT, SUMMARY_BLUE));
        table.addCell(styledCell(formatIndian(payload.weightedAvgWeight(), 3), CELL_BOLD_FONT, Element.ALIGN_RIGHT, SUMMARY_BLUE));
        table.addCell(styledCell(formatIndian(swap ? payload.periodCredit() : payload.periodDebit(), 2), CELL_BOLD_FONT, Element.ALIGN_RIGHT, SUMMARY_BLUE));
        table.addCell(styledCell(formatIndian(swap ? payload.periodDebit() : payload.periodCredit(), 2), CELL_BOLD_FONT, Element.ALIGN_RIGHT, SUMMARY_BLUE));
        table.addCell(styledCell("", CELL_BOLD_FONT, Element.ALIGN_RIGHT, SUMMARY_BLUE));
        table.addCell(styledCell("", CELL_BOLD_FONT, Element.ALIGN_LEFT, SUMMARY_BLUE));
        table.addCell(styledCell("", CELL_BOLD_FONT, Element.ALIGN_LEFT, SUMMARY_BLUE));
    }

    private void addClosingTotalRow(PdfPTable table, LedgerReportPayload payload, boolean swap) {
        PdfPCell labelCell = styledCell("Closing Total", CELL_BOLD_FONT, Element.ALIGN_CENTER, HEADER_BLUE);
        labelCell.setColspan(5);
        table.addCell(labelCell);

        table.addCell(styledCell(formatIndian(swap ? payload.closingCredit() : payload.closingDebit(), 2), CELL_BOLD_FONT, Element.ALIGN_RIGHT, HEADER_BLUE));
        table.addCell(styledCell(formatIndian(swap ? payload.closingDebit() : payload.closingCredit(), 2), CELL_BOLD_FONT, Element.ALIGN_RIGHT, HEADER_BLUE));
        table.addCell(styledCell("", CELL_BOLD_FONT, Element.ALIGN_RIGHT, HEADER_BLUE));
        table.addCell(styledCell("", CELL_BOLD_FONT, Element.ALIGN_LEFT, HEADER_BLUE));
        table.addCell(styledCell("", CELL_BOLD_FONT, Element.ALIGN_LEFT, HEADER_BLUE));
    }

    private void addOutstandingRow(PdfPTable table, LedgerReportPayload payload, boolean swap) {
        PdfPCell labelCell = styledCell("Outstanding", CELL_BOLD_FONT, Element.ALIGN_CENTER, SUMMARY_BLUE);
        labelCell.setColspan(5);
        table.addCell(labelCell);

        String outstandingText = formatIndian(payload.outstanding(), 2);
        table.addCell(styledCell(swap ? "" : outstandingText, CELL_BOLD_FONT, Element.ALIGN_RIGHT, SUMMARY_BLUE));
        table.addCell(styledCell(swap ? outstandingText : "", CELL_BOLD_FONT, Element.ALIGN_RIGHT, SUMMARY_BLUE));
        table.addCell(styledCell("", CELL_BOLD_FONT, Element.ALIGN_RIGHT, SUMMARY_BLUE));
        table.addCell(styledCell("", CELL_BOLD_FONT, Element.ALIGN_LEFT, SUMMARY_BLUE));
        table.addCell(styledCell("", CELL_BOLD_FONT, Element.ALIGN_LEFT, SUMMARY_BLUE));
    }

    private static boolean isSupplierReport(LedgerReportPayload payload) {
        return "Supplier".equalsIgnoreCase(payload.partyLabel());
    }

    private PdfPCell styledCell(String text, Font font, int align, Color bg) {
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

    static Image tryLoadLogo(String pathStr) {
        if (pathStr != null && !pathStr.isBlank()) {
            try {
                Path p = Paths.get(pathStr.trim());
                if (Files.isRegularFile(p)) {
                    return Image.getInstance(Files.readAllBytes(p));
                }
            } catch (Exception ignored) {
                // Fall back to default bundled logo
            }
        }
        try {
            ClassPathResource resource = new ClassPathResource("images/easyledger-logo.png");
            if (resource.exists()) {
                try (InputStream in = resource.getInputStream()) {
                    return Image.getInstance(in.readAllBytes());
                }
            }
        } catch (Exception ignored) {
            // Fall back to text monogram if bundled logo cannot be loaded
        }
        return null;
    }

    static String formatIndian(BigDecimal value, int decimals) {
        BigDecimal safe = (value == null ? BigDecimal.ZERO : value).setScale(decimals, RoundingMode.HALF_UP);
        boolean negative = safe.signum() < 0;
        String plain = safe.abs().toPlainString();
        int dotIdx = plain.indexOf('.');
        String intPart = dotIdx >= 0 ? plain.substring(0, dotIdx) : plain;
        String fracPart = dotIdx >= 0 ? plain.substring(dotIdx) : "";
        return (negative ? "-" : "") + groupIndianDigits(intPart) + fracPart;
    }

    static String formatInteger(int value) {
        boolean negative = value < 0;
        String digits = Integer.toString(Math.abs(value));
        return (negative ? "-" : "") + groupIndianDigits(digits);
    }

    private static String groupIndianDigits(String digits) {
        int len = digits.length();
        if (len <= 3) {
            return digits;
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
        return sb.toString();
    }
}
