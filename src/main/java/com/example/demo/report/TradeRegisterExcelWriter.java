package com.example.demo.report;

import com.example.demo.service.TradeRegisterService.TradeRegisterRow;
import org.springframework.stereotype.Component;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@Component
public class TradeRegisterExcelWriter {
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final int FLUSH_EVERY = 250;

    private static final int STYLE_TITLE = 1;
    private static final int STYLE_SUBTITLE = 2;
    private static final int STYLE_HDR_LEFT = 3;
    private static final int STYLE_HDR_CENTER = 4;
    private static final int STYLE_HDR_RIGHT = 5;
    private static final int STYLE_DATA_LEFT = 6;
    private static final int STYLE_DATA_CENTER = 7;
    private static final int STYLE_DATA_INT = 8;
    private static final int STYLE_DATA_DEC = 9;
    private static final int STYLE_DATA_AMT = 10;
    private static final int STYLE_TOTAL_LEFT = 11;
    private static final int STYLE_TOTAL_INT = 12;
    private static final int STYLE_TOTAL_DEC = 13;

    public ExcelStreamSession openStream(OutputStream out, String title, LocalDate fromDate, LocalDate toDate) {
        try {
            ZipOutputStream zip = new ZipOutputStream(out);
            writeZipEntry(zip, "[Content_Types].xml",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                            + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                            + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                            + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                            + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
                            + "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>"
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
                            + "<sheets><sheet name=\"" + escapeXml(title) + "\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
            writeZipEntry(zip, "xl/_rels/workbook.xml.rels",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                            + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                            + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>"
                            + "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>"
                            + "</Relationships>");
            writeZipEntry(zip, "xl/styles.xml", buildStylesXml());

            zip.putNextEntry(new ZipEntry("xl/worksheets/sheet1.xml"));
            BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(zip, StandardCharsets.UTF_8), 16 * 1024);
            writer.write("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
            writer.write("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">");
            writer.write("<cols>"
                    + "<col min=\"1\" max=\"1\" width=\"14\" customWidth=\"1\"/>"
                    + "<col min=\"2\" max=\"2\" width=\"32\" customWidth=\"1\"/>"
                    + "<col min=\"3\" max=\"3\" width=\"15\" customWidth=\"1\"/>"
                    + "<col min=\"4\" max=\"4\" width=\"12\" customWidth=\"1\"/>"
                    + "<col min=\"5\" max=\"5\" width=\"14\" customWidth=\"1\"/>"
                    + "<col min=\"6\" max=\"6\" width=\"14\" customWidth=\"1\"/>"
                    + "<col min=\"7\" max=\"7\" width=\"18\" customWidth=\"1\"/>"
                    + "</cols>");
            writer.write("<sheetData>");

            ExcelStreamSession session = new ExcelStreamSession(zip, writer);
            session.writeMergedBannerRow(title, STYLE_TITLE, 24);
            session.writeMergedBannerRow("From Date: " + fromDate.format(DATE_FMT) + "    To Date: " + toDate.format(DATE_FMT), STYLE_SUBTITLE, 20);
            session.writeHeaderRow();
            return session;
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to initialize Excel stream", ex);
        }
    }

    public static final class ExcelStreamSession implements AutoCloseable {
        private final ZipOutputStream zip;
        private final BufferedWriter writer;
        private int rowNum = 1;
        private boolean finished = false;

        private ExcelStreamSession(ZipOutputStream zip, BufferedWriter writer) {
            this.zip = zip;
            this.writer = writer;
        }

        public void addRow(TradeRegisterRow row) {
            try {
                writer.write("<row r=\"");
                writer.write(Integer.toString(rowNum));
                writer.write("\">");

                writeStringCell(0, row.date() == null ? "—" : row.date().format(DATE_FMT), STYLE_DATA_CENTER);
                writeStringCell(1, row.partyName() == null || row.partyName().isBlank() ? "—" : row.partyName(), STYLE_DATA_LEFT);
                writeStringCell(2, row.orderType() == null || row.orderType().isBlank() ? "—" : row.orderType(), STYLE_DATA_LEFT);
                writeNumericCell(3, row.qty() == null ? null : BigDecimal.valueOf(row.qty()), STYLE_DATA_INT);
                writeNumericCell(4, TradeRegisterPdfRenderer.isBroiler(row.orderType()) ? row.weight() : null, STYLE_DATA_DEC);
                writeNumericCell(5, row.rate(), STYLE_DATA_DEC);
                writeNumericCell(6, row.amount(), STYLE_DATA_AMT);

                writer.write("</row>");
                rowNum++;
                if (rowNum % FLUSH_EVERY == 0) {
                    writer.flush();
                }
            } catch (IOException ex) {
                throw new IllegalStateException("Failed to stream Excel row", ex);
            }
        }

        public void finish(long totalCount, long totalQty, BigDecimal totalBroilerWeight, BigDecimal totalAmount) {
            if (finished) return;
            try {
                int totalRowNum = rowNum;
                writer.write("<row r=\"");
                writer.write(Integer.toString(totalRowNum));
                writer.write("\" ht=\"20\" customHeight=\"1\">");
                writeStringCell(0, "Total (" + totalCount + " records)", STYLE_TOTAL_LEFT);
                writeEmptyStyledCell(1, STYLE_TOTAL_LEFT);
                writeEmptyStyledCell(2, STYLE_TOTAL_LEFT);
                writeNumericCell(3, BigDecimal.valueOf(totalQty), STYLE_TOTAL_INT);
                writeNumericCell(4, totalBroilerWeight == null ? BigDecimal.ZERO : totalBroilerWeight, STYLE_TOTAL_DEC);
                writeEmptyStyledCell(5, STYLE_TOTAL_DEC);
                writeNumericCell(6, totalAmount == null ? BigDecimal.ZERO : totalAmount, STYLE_TOTAL_DEC);
                writer.write("</row>");

                writer.write("</sheetData>");
                writer.write("<mergeCells count=\"3\">"
                        + "<mergeCell ref=\"A1:G1\"/>"
                        + "<mergeCell ref=\"A2:G2\"/>"
                        + "<mergeCell ref=\"A" + totalRowNum + ":C" + totalRowNum + "\"/>"
                        + "</mergeCells>");
                writer.write("</worksheet>");
                writer.flush();
                zip.closeEntry();
                zip.finish();
                finished = true;
            } catch (IOException ex) {
                throw new IllegalStateException("Failed to finalize Excel stream", ex);
            }
        }

        @Override
        public void close() {
            try {
                if (!finished) {
                    writer.flush();
                    zip.close();
                }
            } catch (IOException ignored) {
            }
        }

        private void writeMergedBannerRow(String text, int style, int height) throws IOException {
            writer.write("<row r=\"");
            writer.write(Integer.toString(rowNum));
            writer.write("\" ht=\"");
            writer.write(Integer.toString(height));
            writer.write("\" customHeight=\"1\">");
            writeStringCell(0, text, style);
            for (int c = 1; c < 7; c++) {
                writeEmptyStyledCell(c, style);
            }
            writer.write("</row>");
            rowNum++;
        }

        private void writeHeaderRow() throws IOException {
            writer.write("<row r=\"");
            writer.write(Integer.toString(rowNum));
            writer.write("\" ht=\"20\" customHeight=\"1\">");
            writeStringCell(0, "Date", STYLE_HDR_CENTER);
            writeStringCell(1, "Party", STYLE_HDR_LEFT);
            writeStringCell(2, "Order Type", STYLE_HDR_LEFT);
            writeStringCell(3, "Qty", STYLE_HDR_RIGHT);
            writeStringCell(4, "Wt", STYLE_HDR_RIGHT);
            writeStringCell(5, "Rate", STYLE_HDR_RIGHT);
            writeStringCell(6, "Amount", STYLE_HDR_RIGHT);
            writer.write("</row>");
            rowNum++;
        }

        private void writeStringCell(int colIdx, String value, int style) throws IOException {
            writer.write("<c r=\"");
            writer.write(colLetter(colIdx));
            writer.write(Integer.toString(rowNum));
            writer.write("\" s=\"");
            writer.write(Integer.toString(style));
            writer.write("\" t=\"inlineStr\"><is><t>");
            writer.write(escapeXml(value));
            writer.write("</t></is></c>");
        }

        private void writeNumericCell(int colIdx, BigDecimal value, int style) throws IOException {
            if (value == null) {
                writeEmptyStyledCell(colIdx, style);
                return;
            }
            writer.write("<c r=\"");
            writer.write(colLetter(colIdx));
            writer.write(Integer.toString(rowNum));
            writer.write("\" s=\"");
            writer.write(Integer.toString(style));
            writer.write("\"><v>");
            writer.write(value.toPlainString());
            writer.write("</v></c>");
        }

        private void writeEmptyStyledCell(int colIdx, int style) throws IOException {
            writer.write("<c r=\"");
            writer.write(colLetter(colIdx));
            writer.write(Integer.toString(rowNum));
            writer.write("\" s=\"");
            writer.write(Integer.toString(style));
            writer.write("\"/>");
        }
    }

    private static String buildStylesXml() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                + "<numFmts count=\"2\">"
                + "<numFmt numFmtId=\"164\" formatCode=\"#,##0\"/>"
                + "<numFmt numFmtId=\"165\" formatCode=\"#,##0.00\"/>"
                + "</numFmts>"
                + "<fonts count=\"4\">"
                + "<font><sz val=\"10\"/><name val=\"Calibri\"/></font>"
                + "<font><b/><sz val=\"10\"/><name val=\"Calibri\"/></font>"
                + "<font><b/><sz val=\"13\"/><color rgb=\"FF1D4E89\"/><name val=\"Calibri\"/></font>"
                + "<font><b/><sz val=\"10\"/><color rgb=\"FF166534\"/><name val=\"Calibri\"/></font>"
                + "</fonts>"
                + "<fills count=\"5\">"
                + "<fill><patternFill patternType=\"none\"/></fill>"
                + "<fill><patternFill patternType=\"gray125\"/></fill>"
                + "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF9BC2D6\"/></patternFill></fill>"
                + "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFBDD7E6\"/></patternFill></fill>"
                + "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFEBF3F8\"/></patternFill></fill>"
                + "</fills>"
                + "<borders count=\"2\">"
                + "<border><left/><right/><top/><bottom/><diagonal/></border>"
                + "<border>"
                + "<left style=\"thin\"><color rgb=\"FF334155\"/></left>"
                + "<right style=\"thin\"><color rgb=\"FF334155\"/></right>"
                + "<top style=\"thin\"><color rgb=\"FF334155\"/></top>"
                + "<bottom style=\"thin\"><color rgb=\"FF334155\"/></bottom>"
                + "<diagonal/>"
                + "</border>"
                + "</borders>"
                + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>"
                + "<cellXfs count=\"14\">"
                + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>"
                + "<xf numFmtId=\"0\" fontId=\"2\" fillId=\"4\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"0\" fontId=\"3\" fillId=\"4\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"left\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"right\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"left\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"164\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyNumberFormat=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"right\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"165\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyNumberFormat=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"right\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"165\" fontId=\"1\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyNumberFormat=\"1\" applyFont=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"right\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"3\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"left\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"164\" fontId=\"1\" fillId=\"3\" borderId=\"1\" xfId=\"0\" applyNumberFormat=\"1\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"right\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"165\" fontId=\"1\" fillId=\"3\" borderId=\"1\" xfId=\"0\" applyNumberFormat=\"1\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"right\" vertical=\"center\"/></xf>"
                + "</cellXfs>"
                + "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>"
                + "</styleSheet>";
    }

    private static String colLetter(int index) {
        StringBuilder col = new StringBuilder();
        int n = index;
        while (n >= 0) {
            col.insert(0, (char) ('A' + (n % 26)));
            n = (n / 26) - 1;
        }
        return col.toString();
    }

    private static String escapeXml(String s) {
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }

    private static void writeZipEntry(ZipOutputStream zip, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
