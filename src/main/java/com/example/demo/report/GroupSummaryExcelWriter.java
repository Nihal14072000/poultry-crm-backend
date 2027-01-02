package com.example.demo.report;

import com.example.demo.service.GroupSummaryService.GroupSummaryRow;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Streaming OOXML Excel writer for Tally-style Group Summary (Opening, Debit, Credit, Closing).
 */
@Component
public class GroupSummaryExcelWriter extends BaseExcelWriter<GroupSummaryExcelWriter.GroupSummaryExcelHeader> {
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd-MMM-yyyy");
    private static final int[] COL_WIDTHS = {38, 22, 18, 18, 22, 20};

    public record GroupSummaryExcelHeader(
            String companyName,
            String groupLabel,
            LocalDate fromDate,
            LocalDate toDate
    ) {}

    public ExcelStreamSession openStream(
            OutputStream out,
            String companyName,
            String groupLabel,
            LocalDate fromDate,
            LocalDate toDate
    ) {
        ExcelSheetStream sheet = openWorkbookStream(
                out,
                new GroupSummaryExcelHeader(companyName, groupLabel, fromDate, toDate)
        );
        return new ExcelStreamSession(sheet);
    }

    @Override
    protected String sheetName(GroupSummaryExcelHeader header) {
        return header.groupLabel();
    }

    @Override
    protected int[] columnWidths() {
        return COL_WIDTHS;
    }

    @Override
    protected void writeBannerAndHeaders(ExcelSheetStream stream, GroupSummaryExcelHeader header) throws IOException {
        stream.writeMergedBannerRow("Group Summary - " + header.groupLabel(), 6, STYLE_TITLE, 24);
        String subtitle = (header.companyName() == null || header.companyName().isBlank()
                ? "Company"
                : header.companyName())
                + "    |    "
                + header.fromDate().format(DATE_FMT)
                + " to "
                + header.toDate().format(DATE_FMT);
        stream.writeMergedBannerRow(subtitle, 6, STYLE_SUBTITLE, 20);

        // Row 3: Particulars | Opening Balance | Transactions (merged C3:D3) | Closing Balance | High/Low Balance
        stream.beginRow(20);
        stream.writeStringCell(0, "Particulars", STYLE_HDR_LEFT);
        stream.writeStringCell(1, "Opening Balance", STYLE_HDR_RIGHT);
        stream.writeStringCell(2, "Transactions", STYLE_HDR_CENTER);
        stream.writeEmptyStyledCell(3, STYLE_HDR_CENTER);
        stream.writeStringCell(4, "Closing Balance", STYLE_HDR_RIGHT);
        stream.writeStringCell(5, "High/Low Balance", STYLE_HDR_RIGHT);
        stream.endRow();

        // Row 4: sub-headers under Transactions
        stream.beginRow(18);
        stream.writeEmptyStyledCell(0, STYLE_HDR_LEFT);
        stream.writeEmptyStyledCell(1, STYLE_HDR_RIGHT);
        stream.writeStringCell(2, "Debit", STYLE_HDR_RIGHT);
        stream.writeStringCell(3, "Credit", STYLE_HDR_RIGHT);
        stream.writeEmptyStyledCell(4, STYLE_HDR_RIGHT);
        stream.writeEmptyStyledCell(5, STYLE_HDR_RIGHT);
        stream.endRow();
    }

    public static final class ExcelStreamSession implements AutoCloseable {
        private final ExcelSheetStream stream;

        private ExcelStreamSession(ExcelSheetStream stream) {
            this.stream = stream;
        }

        public void addRow(GroupSummaryRow row) {
            try {
                stream.beginRow(0);
                stream.writeStringCell(0, row.partyName() == null || row.partyName().isBlank() ? "—" : row.partyName(), STYLE_DATA_LEFT);
                stream.writeNumericCell(1, zeroIfNull(row.openingBalance()), STYLE_DATA_DR_CR);
                stream.writeNumericCell(2, zeroIfNull(row.debit()), STYLE_DATA_AMT);
                stream.writeNumericCell(3, zeroIfNull(row.credit()), STYLE_DATA_AMT);
                stream.writeNumericCell(4, zeroIfNull(row.closingBalance()), STYLE_DATA_DR_CR);
                stream.writeNumericCell(5, zeroIfNull(row.highLowBalance()), STYLE_DATA_AMT);
                stream.endRow();
            } catch (IOException ex) {
                throw new IllegalStateException("Failed to write Group Summary Excel row", ex);
            }
        }

        public void finish(
                long totalParties,
                BigDecimal grandOpening,
                BigDecimal grandDebit,
                BigDecimal grandCredit,
                BigDecimal grandClosing,
                BigDecimal grandHighLow
        ) {
            try {
                stream.beginRow(20);
                stream.writeStringCell(0, "Grand Total (" + totalParties + " parties)", STYLE_TOTAL_LEFT);
                stream.writeNumericCell(1, zeroIfNull(grandOpening), STYLE_TOTAL_DR_CR);
                stream.writeNumericCell(2, zeroIfNull(grandDebit), STYLE_TOTAL_DEC);
                stream.writeNumericCell(3, zeroIfNull(grandCredit), STYLE_TOTAL_DEC);
                stream.writeNumericCell(4, zeroIfNull(grandClosing), STYLE_TOTAL_DR_CR);
                stream.writeNumericCell(5, zeroIfNull(grandHighLow), STYLE_TOTAL_DEC);
                stream.endRow();

                stream.finishSheet(List.of("A1:F1", "A2:F2", "A3:A4", "B3:B4", "C3:D3", "E3:E4", "F3:F4"));
            } catch (IOException ex) {
                throw new IllegalStateException("Failed to finalize Group Summary Excel stream", ex);
            }
        }

        private static BigDecimal zeroIfNull(BigDecimal value) {
            return value == null ? BigDecimal.ZERO : value;
        }

        @Override
        public void close() {
            stream.close();
        }
    }
}
