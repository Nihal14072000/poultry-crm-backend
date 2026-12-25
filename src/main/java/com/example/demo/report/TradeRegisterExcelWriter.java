package com.example.demo.report;

import com.example.demo.service.TradeRegisterService.TradeRegisterRow;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Component
public class TradeRegisterExcelWriter extends BaseExcelWriter<TradeRegisterExcelWriter.RegisterExcelHeader> {
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final int[] COL_WIDTHS = {14, 32, 15, 12, 14, 14, 18};

    public record RegisterExcelHeader(String title, LocalDate fromDate, LocalDate toDate) {}

    public ExcelStreamSession openStream(OutputStream out, String title, LocalDate fromDate, LocalDate toDate) {
        ExcelSheetStream sheet = openWorkbookStream(out, new RegisterExcelHeader(title, fromDate, toDate));
        return new ExcelStreamSession(sheet);
    }

    @Override
    protected String sheetName(RegisterExcelHeader header) {
        return header.title();
    }

    @Override
    protected int[] columnWidths() {
        return COL_WIDTHS;
    }

    @Override
    protected void writeBannerAndHeaders(ExcelSheetStream stream, RegisterExcelHeader header) throws IOException {
        stream.writeMergedBannerRow(header.title(), 7, STYLE_TITLE, 24);
        stream.writeMergedBannerRow(
                "From Date: " + header.fromDate().format(DATE_FMT) + "    To Date: " + header.toDate().format(DATE_FMT),
                7,
                STYLE_SUBTITLE,
                20
        );
        stream.beginRow(20);
        stream.writeStringCell(0, "Date", STYLE_HDR_CENTER);
        stream.writeStringCell(1, "Party", STYLE_HDR_LEFT);
        stream.writeStringCell(2, "Order Type", STYLE_HDR_LEFT);
        stream.writeStringCell(3, "Qty", STYLE_HDR_RIGHT);
        stream.writeStringCell(4, "Wt", STYLE_HDR_RIGHT);
        stream.writeStringCell(5, "Rate", STYLE_HDR_RIGHT);
        stream.writeStringCell(6, "Amount", STYLE_HDR_RIGHT);
        stream.endRow();
    }

    public static final class ExcelStreamSession implements AutoCloseable {
        private final ExcelSheetStream stream;

        private ExcelStreamSession(ExcelSheetStream stream) {
            this.stream = stream;
        }

        public void addRow(TradeRegisterRow row) {
            try {
                stream.beginRow(0);
                stream.writeStringCell(0, row.date() == null ? "—" : row.date().format(DATE_FMT), STYLE_DATA_CENTER);
                stream.writeStringCell(1, row.partyName() == null || row.partyName().isBlank() ? "—" : row.partyName(), STYLE_DATA_LEFT);
                stream.writeStringCell(2, row.orderType() == null || row.orderType().isBlank() ? "—" : row.orderType(), STYLE_DATA_LEFT);
                stream.writeNumericCell(3, row.qty() == null ? null : BigDecimal.valueOf(row.qty()), STYLE_DATA_INT);
                stream.writeNumericCell(4, TradeRegisterPdfRenderer.isBroiler(row.orderType()) ? row.weight() : null, STYLE_DATA_DEC);
                stream.writeNumericCell(5, row.rate(), STYLE_DATA_DEC);
                stream.writeNumericCell(6, row.amount(), STYLE_DATA_AMT);
                stream.endRow();
            } catch (IOException ex) {
                throw new IllegalStateException("Failed to stream Excel row", ex);
            }
        }

        public void finish(long totalCount, long totalQty, BigDecimal totalBroilerWeight, BigDecimal totalAmount) {
            try {
                int totalRowNum = stream.currentRowNumber();
                stream.beginRow(20);
                stream.writeStringCell(0, "Total (" + totalCount + " records)", STYLE_TOTAL_LEFT);
                stream.writeEmptyStyledCell(1, STYLE_TOTAL_LEFT);
                stream.writeEmptyStyledCell(2, STYLE_TOTAL_LEFT);
                stream.writeNumericCell(3, BigDecimal.valueOf(totalQty), STYLE_TOTAL_INT);
                stream.writeNumericCell(4, totalBroilerWeight == null ? BigDecimal.ZERO : totalBroilerWeight, STYLE_TOTAL_DEC);
                stream.writeEmptyStyledCell(5, STYLE_TOTAL_DEC);
                stream.writeNumericCell(6, totalAmount == null ? BigDecimal.ZERO : totalAmount, STYLE_TOTAL_DEC);
                stream.endRow();

                stream.finishSheet(List.of("A1:G1", "A2:G2", "A" + totalRowNum + ":C" + totalRowNum));
            } catch (IOException ex) {
                throw new IllegalStateException("Failed to finalize Excel stream", ex);
            }
        }

        @Override
        public void close() {
            stream.close();
        }
    }
}
