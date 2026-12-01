package com.example.demo.report;

import com.lowagie.text.*;
import com.lowagie.text.pdf.*;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Component
public class PdfReportRenderer {
    private static final Color BORDER = new Color(211, 216, 212);
    private static final Color META_LABEL_BG = new Color(239, 241, 240);
    private static final Color SAGE_BG = new Color(213, 232, 212);
    private static final Color FOREST_GREEN = new Color(29, 77, 43);

    private static final Font TITLE = new Font(Font.HELVETICA, 20, Font.BOLD, new Color(17, 34, 54));
    private static final Font SECTION = new Font(Font.HELVETICA, 12, Font.NORMAL, new Color(92, 104, 96));
    private static final Font LABEL = new Font(Font.HELVETICA, 8, Font.BOLD, new Color(34, 48, 38));
    private static final Font BODY = new Font(Font.HELVETICA, 8, Font.NORMAL, new Color(48, 56, 51));
    private static final Font HEADER = new Font(Font.HELVETICA, 8, Font.BOLD, Color.WHITE);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy");

    public byte[] render(ReportJob job, ReportData data) {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4.rotate(), 32, 32, 28, 34);
            PdfWriter writer = PdfWriter.getInstance(document, output);
            writer.setPageEvent(new Footer());
            document.open();

            Paragraph title = new Paragraph(data.title(), TITLE);
            title.setSpacingAfter(12);
            document.add(title);

            String period = job.reportType().equals("OUTSTANDING")
                    ? "Outstanding as of " + job.toDate().format(DATE)
                    : job.reportType().equals("TRIP_SUMMARY")
                        ? "Trip ID: " + job.filters().get("tripId") + " | " + job.fromDate().format(DATE)
                        : job.fromDate().format(DATE) + " - " + job.toDate().format(DATE);

            PdfPTable metaGrid = new PdfPTable(4);
            metaGrid.setWidthPercentage(100);
            metaGrid.setWidths(new float[]{1.2f, 2.0f, 1.2f, 2.0f});
            addKeyValueRow(metaGrid, "Organization", "Poultry CRM", META_LABEL_BG);
            addKeyValueRow(metaGrid, "Report Type", data.title(), META_LABEL_BG);
            addKeyValueRow(metaGrid, "Reporting Period", period, META_LABEL_BG);
            addKeyValueRow(metaGrid, "Generated Date", LocalDate.now().format(DATE), META_LABEL_BG);
            metaGrid.setSpacingAfter(14);
            document.add(metaGrid);

            Paragraph overviewHeading = new Paragraph("Report Overview", SECTION);
            overviewHeading.setSpacingAfter(5);
            document.add(overviewHeading);

            boolean tripSummary = job.reportType().equals("TRIP_SUMMARY");
            PdfPTable summary = new PdfPTable(2);
            summary.setWidthPercentage(100);
            summary.setWidths(new float[]{1.4f, 3.6f});
            if (tripSummary) {
                addKeyValueRow(summary, "Total Sales", "INR " + money(data.summaryTotals().get("SALES")), SAGE_BG);
                addKeyValueRow(summary, "Total Purchase", "INR " + money(data.summaryTotals().get("PURCHASE")), SAGE_BG);
                addKeyValueRow(summary, "Total Expense", "INR " + money(data.summaryTotals().get("EXPENSE")), SAGE_BG);
                addKeyValueRow(summary, "Estimated Trip Margin", "INR " + money(data.summaryTotals().get("PROFIT")), SAGE_BG);
                addKeyValueRow(summary, "Mortality (Birds)", quantity(data.summaryTotals().get("MORTALITY")), SAGE_BG);
            } else {
                addKeyValueRow(summary, "Total Records", String.valueOf(data.recordCount()), SAGE_BG);
                addKeyValueRow(summary, "Total Amount", "INR " + money(data.totalAmount()), SAGE_BG);
                addKeyValueRow(summary, "Total Quantity", quantity(data.totalQuantity()), SAGE_BG);
            }
            summary.setSpacingAfter(14);
            document.add(summary);

            if (tripSummary) {
                addTripSections(document, data.rows());
            } else {
                Paragraph detailHeading = new Paragraph("Detailed Records", SECTION);
                detailHeading.setSpacingAfter(5);
                document.add(detailHeading);
                addTable(document, data.columns(), data.rows());
            }
            document.close();
            return output.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to render PDF report", ex);
        }
    }

    private void addTripSections(Document document, List<Map<String, Object>> rows) throws DocumentException {
        addTripSection(document, "Trip Details", "TRIP", rows,
                List.of("report_date", "reference_id", "description", "status"));
        addTripSection(document, "Sales", "SALES", rows,
                List.of("report_date", "reference_id", "party_name", "quantity", "weight", "rate", "amount"));
        addTripSection(document, "Purchase", "PURCHASE", rows,
                List.of("report_date", "reference_id", "party_name", "quantity", "weight", "rate", "amount"));
        addTripSection(document, "Mortality", "MORTALITY", rows,
                List.of("report_date", "reference_id", "description", "quantity"));
        addTripSection(document, "Payments", "PAYMENT", rows,
                List.of("report_date", "reference_id", "party_name", "description", "amount", "status"));
        addTripSection(document, "Expenses", "EXPENSE", rows,
                List.of("report_date", "reference_id", "party_name", "description", "amount"));
    }

    private void addTripSection(Document document, String title, String type,
                                List<Map<String, Object>> rows, List<String> columns) throws DocumentException {
        List<Map<String, Object>> sectionRows = rows.stream()
                .filter(row -> type.equals(row.get("record_type")))
                .collect(Collectors.toList());
        Paragraph heading = new Paragraph(title, SECTION);
        heading.setSpacingBefore(8);
        heading.setSpacingAfter(5);
        document.add(heading);
        addTable(document, columns, sectionRows);
    }

    private void addTable(Document document, List<String> columns, List<Map<String, Object>> rows)
            throws DocumentException {
        int columnCount = Math.max(1, columns.size());
        PdfPTable table = new PdfPTable(columnCount);
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        table.setSplitRows(true);
        for (String column : columns) {
            PdfPCell cell = new PdfPCell(new Phrase(label(column), HEADER));
            cell.setBackgroundColor(FOREST_GREEN);
            cell.setBorderColor(BORDER);
            cell.setPadding(6);
            table.addCell(cell);
        }
        for (Map<String, Object> row : rows) {
            for (String column : columns) {
                PdfPCell cell = new PdfPCell(new Phrase(format(row.get(column)), BODY));
                cell.setBorderColor(BORDER);
                cell.setPadding(5);
                table.addCell(cell);
            }
        }
        if (rows.isEmpty()) {
            PdfPCell empty = new PdfPCell(new Phrase("No records found.", BODY));
            empty.setColspan(columnCount);
            empty.setBorderColor(BORDER);
            empty.setPadding(10);
            table.addCell(empty);
        }
        document.add(table);
    }

    private void addKeyValueRow(PdfPTable table, String key, String value, Color labelBackground) {
        PdfPCell keyCell = new PdfPCell(new Phrase(key, LABEL));
        keyCell.setBackgroundColor(labelBackground);
        keyCell.setBorderColor(BORDER);
        keyCell.setPadding(6);
        table.addCell(keyCell);

        PdfPCell valueCell = new PdfPCell(new Phrase(value == null || value.isBlank() ? "-" : value, BODY));
        valueCell.setBackgroundColor(Color.WHITE);
        valueCell.setBorderColor(BORDER);
        valueCell.setPadding(6);
        table.addCell(valueCell);
    }

    private String label(String value) {
        String[] words = value.replace('_', ' ').split(" ");
        StringBuilder result = new StringBuilder();
        for (String word : words) {
            if (!result.isEmpty()) result.append(' ');
            result.append(word.isEmpty() ? word : word.substring(0, 1).toUpperCase() + word.substring(1));
        }
        return result.toString();
    }

    private String format(Object value) {
        if (value == null) return "-";
        if (value instanceof java.sql.Date date) return date.toLocalDate().format(DATE);
        if (value instanceof java.time.LocalDate date) return date.format(DATE);
        if (value instanceof BigDecimal decimal) return money(decimal);
        return value.toString();
    }

    private String money(BigDecimal value) {
        return value == null ? "0.00" : value.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    private String quantity(BigDecimal value) {
        return value == null ? "0" : value.stripTrailingZeros().toPlainString();
    }

    private static class Footer extends PdfPageEventHelper {
        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            PdfContentByte canvas = writer.getDirectContent();
            Phrase footer = new Phrase("Poultry CRM | Confidential Business Report     Page " + writer.getPageNumber(),
                    new Font(Font.HELVETICA, 7, Font.ITALIC, Color.GRAY));
            ColumnText.showTextAligned(canvas, Element.ALIGN_RIGHT, footer,
                    document.right(), document.bottom() - 18, 0);
        }
    }
}
