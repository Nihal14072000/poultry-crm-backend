package com.example.demo.report;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Template-method base class for streaming OOXML (.xlsx) workbook writers.
 * Handles ZIP packaging, shared styles/borders/number-formats, and buffered row streaming.
 */
public abstract class BaseExcelWriter<H> {
    protected static final int FLUSH_EVERY = 250;

    protected static final int STYLE_TITLE = 1;
    protected static final int STYLE_SUBTITLE = 2;
    protected static final int STYLE_HDR_LEFT = 3;
    protected static final int STYLE_HDR_CENTER = 4;
    protected static final int STYLE_HDR_RIGHT = 5;
    protected static final int STYLE_DATA_LEFT = 6;
    protected static final int STYLE_DATA_CENTER = 7;
    protected static final int STYLE_DATA_INT = 8;
    protected static final int STYLE_DATA_DEC = 9;
    protected static final int STYLE_DATA_AMT = 10;
    protected static final int STYLE_TOTAL_LEFT = 11;
    protected static final int STYLE_TOTAL_INT = 12;
    protected static final int STYLE_TOTAL_DEC = 13;
    protected static final int STYLE_DATA_DR_CR = 14;
    protected static final int STYLE_TOTAL_DR_CR = 15;

    protected final ExcelSheetStream openWorkbookStream(OutputStream out, H header) {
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
                            + "<sheets><sheet name=\"" + escapeXml(sheetName(header)) + "\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
            writeZipEntry(zip, "xl/_rels/workbook.xml.rels",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                            + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                            + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>"
                            + "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>"
                            + "</Relationships>");
            writeZipEntry(zip, "xl/styles.xml", stylesXml());

            zip.putNextEntry(new ZipEntry("xl/worksheets/sheet1.xml"));
            BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(zip, StandardCharsets.UTF_8), 16 * 1024);
            writer.write("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
            writer.write("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">");

            String sheetViews = sheetViewsXml();
            if (sheetViews != null && !sheetViews.isBlank()) {
                writer.write(sheetViews);
            }

            int[] widths = columnWidths();
            if (widths.length > 0) {
                writer.write("<cols>");
                for (int i = 0; i < widths.length; i++) {
                    writer.write("<col min=\"" + (i + 1) + "\" max=\"" + (i + 1)
                            + "\" width=\"" + widths[i] + "\" customWidth=\"1\"/>");
                }
                writer.write("</cols>");
            }
            writer.write("<sheetData>");

            ExcelSheetStream stream = new ExcelSheetStream(zip, writer);
            writeBannerAndHeaders(stream, header);
            return stream;
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to initialize Excel stream", ex);
        }
    }

    protected String stylesXml() {
        return buildStylesXml();
    }

    protected String sheetViewsXml() {
        return "";
    }

    protected abstract String sheetName(H header);

    protected abstract int[] columnWidths();

    protected abstract void writeBannerAndHeaders(ExcelSheetStream stream, H header) throws IOException;

    public static final class ExcelSheetStream implements AutoCloseable {
        private final ZipOutputStream zip;
        private final BufferedWriter writer;
        private int rowNum = 1;
        private boolean finished = false;

        private ExcelSheetStream(ZipOutputStream zip, BufferedWriter writer) {
            this.zip = zip;
            this.writer = writer;
        }

        public int currentRowNumber() {
            return rowNum;
        }

        public void beginRow(int height) throws IOException {
            writer.write("<row r=\"");
            writer.write(Integer.toString(rowNum));
            if (height > 0) {
                writer.write("\" ht=\"");
                writer.write(Integer.toString(height));
                writer.write("\" customHeight=\"1");
            }
            writer.write("\">");
        }

        public void endRow() throws IOException {
            writer.write("</row>");
            rowNum++;
            if (rowNum % FLUSH_EVERY == 0) {
                writer.flush();
            }
        }

        public void writeMergedBannerRow(String text, int colCount, int style, int height) throws IOException {
            beginRow(height);
            writeStringCell(0, text, style);
            for (int c = 1; c < colCount; c++) {
                writeEmptyStyledCell(c, style);
            }
            endRow();
        }

        public void writeStringCell(int colIdx, String value, int style) throws IOException {
            writer.write("<c r=\"");
            writer.write(colLetter(colIdx));
            writer.write(Integer.toString(rowNum));
            writer.write("\" s=\"");
            writer.write(Integer.toString(style));
            writer.write("\" t=\"inlineStr\"><is><t>");
            writer.write(escapeXml(value == null ? "" : value));
            writer.write("</t></is></c>");
        }

        public void writeNumericCell(int colIdx, BigDecimal value, int style) throws IOException {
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

        public void writeEmptyStyledCell(int colIdx, int style) throws IOException {
            writer.write("<c r=\"");
            writer.write(colLetter(colIdx));
            writer.write(Integer.toString(rowNum));
            writer.write("\" s=\"");
            writer.write(Integer.toString(style));
            writer.write("\"/>");
        }

        public void writeFormulaCell(int colIdx, String formula, BigDecimal cachedValue, int style) throws IOException {
            writer.write("<c r=\"");
            writer.write(colLetter(colIdx));
            writer.write(Integer.toString(rowNum));
            writer.write("\" s=\"");
            writer.write(Integer.toString(style));
            writer.write("\"><f>");
            writer.write(escapeXml(formula));
            writer.write("</f>");
            if (cachedValue != null) {
                writer.write("<v>");
                writer.write(cachedValue.toPlainString());
                writer.write("</v>");
            }
            writer.write("</c>");
        }

        public void finishSheet(List<String> mergeRefs) throws IOException {
            finishSheet(mergeRefs, null);
        }

        public void finishSheet(List<String> mergeRefs, String autoFilterRef) throws IOException {
            if (finished) return;
            writer.write("</sheetData>");
            if (autoFilterRef != null && !autoFilterRef.isBlank()) {
                writer.write("<autoFilter ref=\"");
                writer.write(autoFilterRef);
                writer.write("\"/>");
            }
            if (mergeRefs != null && !mergeRefs.isEmpty()) {
                writer.write("<mergeCells count=\"");
                writer.write(Integer.toString(mergeRefs.size()));
                writer.write("\">");
                for (String ref : mergeRefs) {
                    writer.write("<mergeCell ref=\"");
                    writer.write(ref);
                    writer.write("\"/>");
                }
                writer.write("</mergeCells>");
            }
            writer.write("</worksheet>");
            writer.flush();
            zip.closeEntry();
            zip.finish();
            finished = true;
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
    }

    protected static String buildStylesXml() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                + "<numFmts count=\"3\">"
                + "<numFmt numFmtId=\"164\" formatCode=\"#,##0\"/>"
                + "<numFmt numFmtId=\"165\" formatCode=\"#,##0.00\"/>"
                + "<numFmt numFmtId=\"166\" formatCode=\"#,##0.00&quot; Dr&quot;;#,##0.00&quot; Cr&quot;;0.00\"/>"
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
                + "<cellXfs count=\"16\">"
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
                + "<xf numFmtId=\"166\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyNumberFormat=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"right\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"166\" fontId=\"1\" fillId=\"3\" borderId=\"1\" xfId=\"0\" applyNumberFormat=\"1\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"right\" vertical=\"center\"/></xf>"
                + "</cellXfs>"
                + "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>"
                + "</styleSheet>";
    }

    protected static String colLetter(int index) {
        StringBuilder col = new StringBuilder();
        int n = index;
        while (n >= 0) {
            col.insert(0, (char) ('A' + (n % 26)));
            n = (n / 26) - 1;
        }
        return col.toString();
    }

    protected static String escapeXml(String s) {
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }

    protected static void writeZipEntry(ZipOutputStream zip, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
