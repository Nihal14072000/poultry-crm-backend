package com.example.demo.service;

import com.example.demo.dto.LayerCommerceDtos.ReportTable;
import com.lowagie.text.*;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Exports any ReportTable into PDF (OpenPDF) or Excel (.xlsx OOXML) in memory.
 */
@Service
public class LayerReportExportService {

    public byte[] toPdf(ReportTable report) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            Rectangle pageSize = report.columns().size() > 6 ? PageSize.A4.rotate() : PageSize.A4;
            Document doc = new Document(pageSize, 24, 24, 24, 24);
            PdfWriter.getInstance(doc, baos);
            doc.open();

            Font titleFont = new Font(Font.HELVETICA, 14, Font.BOLD, new Color(24, 40, 28));
            Font subFont = new Font(Font.HELVETICA, 9, Font.NORMAL, new Color(90, 100, 92));
            Font headFont = new Font(Font.HELVETICA, 8, Font.BOLD, Color.WHITE);
            Font bodyFont = new Font(Font.HELVETICA, 8, Font.NORMAL, Color.BLACK);
            Font boldFont = new Font(Font.HELVETICA, 8, Font.BOLD, Color.BLACK);

            Paragraph title = new Paragraph(report.title(), titleFont);
            doc.add(title);
            if (report.subtitle() != null && !report.subtitle().isBlank()) {
                Paragraph sub = new Paragraph(report.subtitle(), subFont);
                sub.setSpacingAfter(10);
                doc.add(sub);
            }

            if (report.columns().isEmpty()) {
                doc.add(new Paragraph("No columns to display.", bodyFont));
                doc.close();
                return baos.toByteArray();
            }

            PdfPTable table = new PdfPTable(report.columns().size());
            table.setWidthPercentage(100);
            for (String col : report.columns()) {
                PdfPCell c = new PdfPCell(new Phrase(col, headFont));
                c.setBackgroundColor(new Color(49, 95, 69));
                c.setPadding(5);
                table.addCell(c);
            }
            for (List<String> row : report.rows()) {
                for (int i = 0; i < report.columns().size(); i++) {
                    String val = i < row.size() && row.get(i) != null ? row.get(i) : "";
                    PdfPCell c = new PdfPCell(new Phrase(val, bodyFont));
                    c.setPadding(4);
                    table.addCell(c);
                }
            }
            if (report.totalsRow() != null && !report.totalsRow().isEmpty()) {
                for (int i = 0; i < report.columns().size(); i++) {
                    String val = i < report.totalsRow().size() && report.totalsRow().get(i) != null ? report.totalsRow().get(i) : "";
                    PdfPCell c = new PdfPCell(new Phrase(val, boldFont));
                    c.setBackgroundColor(new Color(238, 242, 237));
                    c.setPadding(5);
                    table.addCell(c);
                }
            }
            doc.add(table);
            doc.close();
            return baos.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to generate report PDF", e);
        }
    }

    public byte[] toExcelXlsx(ReportTable report) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             ZipOutputStream zip = new ZipOutputStream(baos)) {
            writeZipEntry(zip, "[Content_Types].xml",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                            + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                            + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                            + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                            + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
                            + "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
                            + "</Types>");
            writeZipEntry(zip, "_rels/.rels",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                            + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                            + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>"
                            + "</Relationships>");
            writeZipEntry(zip, "xl/workbook.xml",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                            + "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
                            + "<sheets><sheet name=\"Report\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
            writeZipEntry(zip, "xl/_rels/workbook.xml.rels",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                            + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                            + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>"
                            + "</Relationships>");

            StringBuilder sheet = new StringBuilder();
            sheet.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
            sheet.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>");
            int rowNum = 1;
            rowNum = appendRow(sheet, rowNum, List.of(report.title()));
            if (report.subtitle() != null && !report.subtitle().isBlank()) {
                rowNum = appendRow(sheet, rowNum, List.of(report.subtitle()));
            }
            rowNum = appendRow(sheet, rowNum, report.columns());
            for (List<String> r : report.rows()) {
                rowNum = appendRow(sheet, rowNum, r);
            }
            if (report.totalsRow() != null && !report.totalsRow().isEmpty()) {
                appendRow(sheet, rowNum, report.totalsRow());
            }
            sheet.append("</sheetData></worksheet>");
            writeZipEntry(zip, "xl/worksheets/sheet1.xml", sheet.toString());
            zip.finish();
            return baos.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to generate Excel workbook", e);
        }
    }

    private int appendRow(StringBuilder sb, int rowNum, List<String> cells) {
        sb.append("<row r=\"").append(rowNum).append("\">");
        for (int i = 0; i < cells.size(); i++) {
            String ref = colLetter(i) + rowNum;
            String val = cells.get(i) == null ? "" : cells.get(i);
            sb.append("<c r=\"").append(ref).append("\" t=\"inlineStr\"><is><t>")
                    .append(escapeXml(val))
                    .append("</t></is></c>");
        }
        sb.append("</row>");
        return rowNum + 1;
    }

    private String colLetter(int index) {
        StringBuilder col = new StringBuilder();
        int n = index;
        while (n >= 0) {
            col.insert(0, (char) ('A' + (n % 26)));
            n = (n / 26) - 1;
        }
        return col.toString();
    }

    private String escapeXml(String s) {
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }

    private void writeZipEntry(ZipOutputStream zip, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
