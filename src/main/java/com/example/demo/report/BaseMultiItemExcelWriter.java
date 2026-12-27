package com.example.demo.report;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Shared TallyPrime multi-item voucher Excel writer for Sales and Purchase registers.
 */
public abstract class BaseMultiItemExcelWriter extends BaseExcelWriter<BaseMultiItemExcelWriter.MultiItemHeader> {
    private static final LocalDate EXCEL_EPOCH = LocalDate.of(1899, 12, 30);
    private static final int[] COL_WIDTHS = {12, 13, 14, 26, 40, 20, 17, 13, 15, 15, 18, 26};

    private static final int S_HEADER = 1;
    private static final int S_TEXT = 2;
    private static final int S_CENTER = 3;
    private static final int S_DATE = 4;
    private static final int S_QTY_INT = 5;
    private static final int S_QTY_WT = 6;
    private static final int S_MONEY = 7;
    private static final int S_TEXT_ALT = 8;
    private static final int S_CENTER_ALT = 9;
    private static final int S_DATE_ALT = 10;
    private static final int S_QTY_INT_ALT = 11;
    private static final int S_QTY_WT_ALT = 12;
    private static final int S_MONEY_ALT = 13;

    public record MultiItemHeader(
            String sheetTitle,
            String ledgerColumnHeader,
            String fixedLedgerName,
            String voucherType
    ) {}

    public record TradeItemLine(
            String srNo,
            LocalDate invDate,
            String partyLedger,
            String itemName,
            Integer qty,
            BigDecimal weight,
            BigDecimal rate,
            BigDecimal amount,
            String tripNumber,
            boolean isBroiler
    ) {}

    protected StreamSession openStream(OutputStream out, MultiItemHeader header) {
        ExcelSheetStream sheet = openWorkbookStream(out, header);
        return new StreamSession(sheet, header);
    }

    @Override
    protected String sheetName(MultiItemHeader header) {
        return header.sheetTitle();
    }

    @Override
    protected int[] columnWidths() {
        return COL_WIDTHS;
    }

    @Override
    protected String sheetViewsXml() {
        return "<sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews>";
    }

    @Override
    protected String stylesXml() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                + "<numFmts count=\"4\">"
                + "<numFmt numFmtId=\"164\" formatCode=\"dd-mm-yyyy\"/>"
                + "<numFmt numFmtId=\"165\" formatCode=\"#,##0\"/>"
                + "<numFmt numFmtId=\"166\" formatCode=\"#,##0.000\"/>"
                + "<numFmt numFmtId=\"167\" formatCode=\"#,##0.00\"/>"
                + "</numFmts>"
                + "<fonts count=\"2\">"
                + "<font><sz val=\"10\"/><name val=\"Calibri\"/></font>"
                + "<font><b/><sz val=\"10\"/><color rgb=\"FFFFFFFF\"/><name val=\"Calibri\"/></font>"
                + "</fonts>"
                + "<fills count=\"4\">"
                + "<fill><patternFill patternType=\"none\"/></fill>"
                + "<fill><patternFill patternType=\"gray125\"/></fill>"
                + "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF1B4965\"/></patternFill></fill>"
                + "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFEEF4F8\"/></patternFill></fill>"
                + "</fills>"
                + "<borders count=\"2\">"
                + "<border><left/><right/><top/><bottom/><diagonal/></border>"
                + "<border>"
                + "<left style=\"thin\"><color rgb=\"FFD0DCE5\"/></left>"
                + "<right style=\"thin\"><color rgb=\"FFD0DCE5\"/></right>"
                + "<top style=\"thin\"><color rgb=\"FFD0DCE5\"/></top>"
                + "<bottom style=\"thin\"><color rgb=\"FFD0DCE5\"/></bottom>"
                + "<diagonal/>"
                + "</border>"
                + "</borders>"
                + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>"
                + "<cellXfs count=\"14\">"
                + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>"
                // 1: Header (#1B4965, white bold)
                + "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\" wrapText=\"1\"/></xf>"
                // 2..7 Normal fill
                + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"left\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"164\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyNumberFormat=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"165\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyNumberFormat=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"right\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"166\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyNumberFormat=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"right\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"167\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyNumberFormat=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"right\" vertical=\"center\"/></xf>"
                // 8..13 Alternating group fill (#EEF4F8)
                + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"3\" borderId=\"1\" xfId=\"0\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"left\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"3\" borderId=\"1\" xfId=\"0\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"164\" fontId=\"0\" fillId=\"3\" borderId=\"1\" xfId=\"0\" applyNumberFormat=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"165\" fontId=\"0\" fillId=\"3\" borderId=\"1\" xfId=\"0\" applyNumberFormat=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"right\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"166\" fontId=\"0\" fillId=\"3\" borderId=\"1\" xfId=\"0\" applyNumberFormat=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"right\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"167\" fontId=\"0\" fillId=\"3\" borderId=\"1\" xfId=\"0\" applyNumberFormat=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"right\" vertical=\"center\"/></xf>"
                + "</cellXfs>"
                + "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>"
                + "</styleSheet>";
    }

    @Override
    protected void writeBannerAndHeaders(ExcelSheetStream stream, MultiItemHeader header) throws IOException {
        String[] headers = {
                "Sr No", "Inv Date", "Voucher Type", "Party Ledger", header.ledgerColumnHeader(),
                "Item Name", "Billed Qty / Wt.", "Item Rate", "Item Amount", "Total",
                "Item Description", "Narration"
        };
        stream.beginRow(22);
        for (int i = 0; i < headers.length; i++) {
            stream.writeStringCell(i, headers[i], S_HEADER);
        }
        stream.endRow();
    }

    public static final class StreamSession implements AutoCloseable {
        private final ExcelSheetStream stream;
        private final MultiItemHeader header;
        private int groupIndex = 0;

        private StreamSession(ExcelSheetStream stream, MultiItemHeader header) {
            this.stream = stream;
            this.header = header;
        }

        public void writeVoucherGroup(List<TradeItemLine> lines) {
            if (lines == null || lines.isEmpty()) return;
            groupIndex++;
            boolean alt = (groupIndex % 2 == 0);
            int sText = alt ? S_TEXT_ALT : S_TEXT;
            int sCenter = alt ? S_CENTER_ALT : S_CENTER;
            int sDate = alt ? S_DATE_ALT : S_DATE;
            int sQtyInt = alt ? S_QTY_INT_ALT : S_QTY_INT;
            int sQtyWt = alt ? S_QTY_WT_ALT : S_QTY_WT;
            int sMoney = alt ? S_MONEY_ALT : S_MONEY;

            int startRow = stream.currentRowNumber();
            int endRow = startRow + lines.size() - 1;

            BigDecimal groupTotal = BigDecimal.ZERO;
            for (TradeItemLine line : lines) {
                BigDecimal billed = billedValue(line);
                BigDecimal rate = line.rate() == null ? BigDecimal.ZERO : line.rate().setScale(2, RoundingMode.HALF_UP);
                BigDecimal lineAmt = billed.multiply(rate).setScale(2, RoundingMode.HALF_UP);
                groupTotal = groupTotal.add(lineAmt);
            }

            try {
                for (int i = 0; i < lines.size(); i++) {
                    TradeItemLine line = lines.get(i);
                    boolean isFirst = (i == 0);
                    int r = stream.currentRowNumber();

                    BigDecimal billed = billedValue(line);
                    BigDecimal rate = line.rate() == null ? BigDecimal.ZERO : line.rate().setScale(2, RoundingMode.HALF_UP);
                    BigDecimal cachedLineAmt = billed.multiply(rate).setScale(2, RoundingMode.HALF_UP);

                    stream.beginRow(0);
                    stream.writeNumericCell(0, BigDecimal.valueOf(groupIndex), sCenter);
                    writeExcelDate(1, line.invDate(), sDate);
                    stream.writeStringCell(2, header.voucherType(), sCenter);
                    if (isFirst) {
                        stream.writeStringCell(3, line.partyLedger() == null ? "" : line.partyLedger(), sText);
                    } else {
                        stream.writeEmptyStyledCell(3, sText);
                    }
                    stream.writeStringCell(4, header.fixedLedgerName(), sText);
                    stream.writeStringCell(5, line.itemName() == null ? "" : line.itemName(), sText);
                    stream.writeNumericCell(6, billed, line.isBroiler() ? sQtyWt : sQtyInt);
                    stream.writeNumericCell(7, rate, sMoney);
                    stream.writeFormulaCell(8, "G" + r + "*H" + r, cachedLineAmt, sMoney);

                    if (isFirst) {
                        String totalFormula = lines.size() == 1 ? "I" + r : "SUM(I" + startRow + ":I" + endRow + ")";
                        stream.writeFormulaCell(9, totalFormula, groupTotal.setScale(2, RoundingMode.HALF_UP), sMoney);
                    } else {
                        stream.writeEmptyStyledCell(9, sMoney);
                    }

                    String desc = (line.isBroiler() && line.qty() != null && line.qty() > 0)
                            ? (line.qty() + " Birds")
                            : "";
                    if (desc.isEmpty()) {
                        stream.writeEmptyStyledCell(10, sText);
                    } else {
                        stream.writeStringCell(10, desc, sText);
                    }

                    if (isFirst && line.tripNumber() != null && !line.tripNumber().isBlank()) {
                        stream.writeStringCell(11, line.tripNumber(), sText);
                    } else {
                        stream.writeEmptyStyledCell(11, sText);
                    }
                    stream.endRow();
                }
            } catch (IOException ex) {
                throw new IllegalStateException("Failed to write multi-item voucher rows", ex);
            }
        }

        public void finish() {
            try {
                int lastRow = Math.max(1, stream.currentRowNumber() - 1);
                stream.finishSheet(List.of(), "A1:L" + lastRow);
            } catch (IOException ex) {
                throw new IllegalStateException("Failed to finalize multi-item Excel", ex);
            }
        }

        @Override
        public void close() {
            stream.close();
        }

        private void writeExcelDate(int colIdx, LocalDate date, int style) throws IOException {
            if (date == null) {
                stream.writeEmptyStyledCell(colIdx, style);
                return;
            }
            long serial = ChronoUnit.DAYS.between(EXCEL_EPOCH, date);
            stream.writeNumericCell(colIdx, BigDecimal.valueOf(serial), style);
        }

        private static BigDecimal billedValue(TradeItemLine line) {
            if (line.isBroiler()) {
                return line.weight() == null
                        ? BigDecimal.ZERO.setScale(3, RoundingMode.HALF_UP)
                        : line.weight().setScale(3, RoundingMode.HALF_UP);
            }
            return BigDecimal.valueOf(line.qty() == null ? 0 : line.qty());
        }
    }
}
