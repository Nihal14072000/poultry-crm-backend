package com.example.demo.tally.xml;

import com.example.demo.report.BasePdfRenderer;
import com.example.demo.tally.dto.TallySyncDtos.TallyConfigDto;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class TallyXmlBuilder {
    private static final DateTimeFormatter TALLY_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final Pattern CREATED_PAT = Pattern.compile("<CREATED>(\\d+)</CREATED>", Pattern.CASE_INSENSITIVE);
    private static final Pattern ALTERED_PAT = Pattern.compile("<ALTERED>(\\d+)</ALTERED>", Pattern.CASE_INSENSITIVE);
    private static final Pattern ERRORS_PAT = Pattern.compile("<ERRORS>(\\d+)</ERRORS>", Pattern.CASE_INSENSITIVE);
    private static final Pattern LINEERROR_PAT = Pattern.compile("<LINEERROR>(.*?)</LINEERROR>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    public record PartyMaster(String ledgerName, String parentGroup, BigDecimal openingBalance, String contact, String location) {}

    public record StockItemMaster(String name, String baseUnit) {}

    public record VoucherData(
            String entityType,
            Integer entityId,
            String remoteId,
            String voucherType,
            LocalDate date,
            String partyLedgerName,
            String voucherNumber,
            String reference,
            String narration,
            String contraLedgerName,
            String stockItemName,
            Integer qty,
            BigDecimal weight,
            BigDecimal rate,
            BigDecimal amount,
            boolean isBroiler
    ) {}

    public record ParsedTallyResponse(int created, int altered, int errors, String lineError) {}

    public String buildMastersXml(
            TallyConfigDto config,
            List<StockItemMaster> stockItems,
            List<String> expenseLedgers,
            List<PartyMaster> parties
    ) {
        StringBuilder xml = new StringBuilder(8192);
        appendEnvelopeHeader(xml, "All Masters", config.companyName());

        // Units
        appendUnit(xml, "kgs", 2);
        appendUnit(xml, "nos", 0);

        // Stock Group & Items
        xml.append("<TALLYMESSAGE xmlns:UDF=\"TallyUDF\">");
        xml.append("<STOCKGROUP NAME=\"Poultry\" ACTION=\"Create\">");
        tag(xml, "NAME", "Poultry");
        xml.append("</STOCKGROUP></TALLYMESSAGE>");

        for (StockItemMaster item : stockItems) {
            xml.append("<TALLYMESSAGE xmlns:UDF=\"TallyUDF\">");
            xml.append("<STOCKITEM NAME=\"").append(escAttr(item.name())).append("\" ACTION=\"Create\">");
            tag(xml, "NAME", item.name());
            tag(xml, "PARENT", "Poultry");
            tag(xml, "BASEUNITS", item.baseUnit());
            xml.append("</STOCKITEM></TALLYMESSAGE>");
        }

        // Base accounting ledgers
        appendLedger(xml, config.salesLedger(), "Sales Accounts", BigDecimal.ZERO, null, null);
        appendLedger(xml, config.purchaseLedger(), "Purchase Accounts", BigDecimal.ZERO, null, null);
        appendLedger(xml, config.cashLedger(), "Cash-in-Hand", BigDecimal.ZERO, null, null);
        appendLedger(xml, config.bankLedger(), "Bank Accounts", BigDecimal.ZERO, null, null);

        for (String expenseLedger : expenseLedgers) {
            appendLedger(xml, expenseLedger, "Indirect Expenses", BigDecimal.ZERO, null, null);
        }

        for (PartyMaster party : parties) {
            appendLedger(xml, party.ledgerName(), party.parentGroup(), party.openingBalance(), party.contact(), party.location());
        }

        appendEnvelopeFooter(xml);
        return xml.toString();
    }

    public String buildVouchersXml(TallyConfigDto config, List<VoucherData> vouchers) {
        StringBuilder xml = new StringBuilder(16384);
        appendEnvelopeHeader(xml, "Vouchers", config.companyName());

        for (VoucherData v : vouchers) {
            boolean isInvoice = "Sales".equals(v.voucherType()) || "Purchase".equals(v.voucherType());
            xml.append("<TALLYMESSAGE xmlns:UDF=\"TallyUDF\">");
            xml.append("<VOUCHER REMOTEID=\"").append(escAttr(v.remoteId()))
                    .append("\" VCHTYPE=\"").append(escAttr(v.voucherType()))
                    .append("\" ACTION=\"Create\"");
            if (isInvoice) {
                xml.append(" OBJVIEW=\"Invoice Voucher View\"");
            }
            xml.append(">");

            tag(xml, "GUID", v.remoteId());
            tag(xml, "DATE", v.date().format(TALLY_DATE));
            tag(xml, "VOUCHERTYPENAME", v.voucherType());
            if (v.voucherNumber() != null && !v.voucherNumber().isBlank()) {
                tag(xml, "VOUCHERNUMBER", v.voucherNumber());
            }
            if (v.reference() != null && !v.reference().isBlank()) {
                tag(xml, "REFERENCE", v.reference());
            }
            tag(xml, "PARTYLEDGERNAME", v.partyLedgerName());
            if (isInvoice) {
                tag(xml, "PERSISTEDVIEW", "Invoice Voucher View");
                tag(xml, "ISINVOICE", "Yes");
            }
            if (v.narration() != null && !v.narration().isBlank()) {
                tag(xml, "NARRATION", v.narration());
            }

            BigDecimal amt = v.amount().setScale(2, RoundingMode.HALF_UP);
            switch (v.voucherType()) {
                case "Sales" -> appendSalesEntries(xml, config, v, amt);
                case "Purchase" -> appendPurchaseEntries(xml, config, v, amt);
                case "Receipt" -> appendReceiptEntries(xml, v, amt);
                case "Payment" -> appendPaymentEntries(xml, v, amt);
                default -> throw new IllegalArgumentException("Unsupported Tally voucher type: " + v.voucherType());
            }

            xml.append("</VOUCHER></TALLYMESSAGE>");
        }

        appendEnvelopeFooter(xml);
        return xml.toString();
    }

    public ParsedTallyResponse parseResponse(String responseXml) {
        if (responseXml == null || responseXml.isBlank()) {
            return new ParsedTallyResponse(0, 0, 1, "Empty response from TallyPrime.");
        }
        int created = extractInt(CREATED_PAT, responseXml);
        int altered = extractInt(ALTERED_PAT, responseXml);
        int errors = extractInt(ERRORS_PAT, responseXml);
        String lineError = null;
        Matcher m = LINEERROR_PAT.matcher(responseXml);
        if (m.find()) {
            lineError = unescapeXml(m.group(1)).trim();
            if (errors == 0 && !lineError.isEmpty()) {
                errors = 1;
            }
        }
        return new ParsedTallyResponse(created, altered, errors, lineError);
    }

    private static void appendSalesEntries(StringBuilder xml, TallyConfigDto config, VoucherData v, BigDecimal amt) {
        // Customer Debit (-)
        appendLedgerEntry(xml, v.partyLedgerName(), true, amt.negate());
        // Item Inventory Credit (+)
        appendInventoryEntry(xml, config.salesLedger(), v, false, amt);
    }

    private static void appendPurchaseEntries(StringBuilder xml, TallyConfigDto config, VoucherData v, BigDecimal amt) {
        // Supplier Credit (+)
        appendLedgerEntry(xml, v.partyLedgerName(), false, amt);
        // Item Inventory Debit (-)
        appendInventoryEntry(xml, config.purchaseLedger(), v, true, amt.negate());
    }

    private static void appendReceiptEntries(StringBuilder xml, VoucherData v, BigDecimal amt) {
        // Cash/Bank Debit (-), Customer Credit (+)
        appendLedgerEntry(xml, v.contraLedgerName(), true, amt.negate());
        appendLedgerEntry(xml, v.partyLedgerName(), false, amt);
    }

    private static void appendPaymentEntries(StringBuilder xml, VoucherData v, BigDecimal amt) {
        // Supplier/Expense Debit (-), Cash/Bank Credit (+)
        appendLedgerEntry(xml, v.partyLedgerName(), true, amt.negate());
        appendLedgerEntry(xml, v.contraLedgerName(), false, amt);
    }

    private static void appendLedgerEntry(StringBuilder xml, String ledgerName, boolean deemedPositive, BigDecimal signedAmt) {
        xml.append("<LEDGERENTRIES.LIST>");
        tag(xml, "LEDGERNAME", ledgerName);
        tag(xml, "ISDEEMEDPOSITIVE", deemedPositive ? "Yes" : "No");
        tag(xml, "AMOUNT", signedAmt.setScale(2, RoundingMode.HALF_UP).toPlainString());
        xml.append("</LEDGERENTRIES.LIST>");
    }

    private static void appendInventoryEntry(
            StringBuilder xml,
            String accountingLedger,
            VoucherData v,
            boolean deemedPositive,
            BigDecimal signedAmt
    ) {
        String unit = v.isBroiler() ? "kgs" : "nos";
        BigDecimal qtyVal = v.isBroiler()
                ? (v.weight() != null && v.weight().signum() > 0 ? v.weight() : BigDecimal.ONE).setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.valueOf(v.qty() != null && v.qty() > 0 ? v.qty() : 1);
        BigDecimal rateVal = (v.rate() != null && v.rate().signum() > 0)
                ? v.rate().setScale(2, RoundingMode.HALF_UP)
                : signedAmt.abs().divide(qtyVal, 2, RoundingMode.HALF_UP);
        String qtyStr = qtyVal.toPlainString() + " " + unit;
        String rateStr = rateVal.toPlainString() + "/" + unit;
        String amtStr = signedAmt.setScale(2, RoundingMode.HALF_UP).toPlainString();

        xml.append("<ALLINVENTORYENTRIES.LIST>");
        tag(xml, "STOCKITEMNAME", v.stockItemName());
        tag(xml, "ISDEEMEDPOSITIVE", deemedPositive ? "Yes" : "No");
        tag(xml, "ACTUALQTY", qtyStr);
        tag(xml, "BILLEDQTY", qtyStr);
        tag(xml, "RATE", rateStr);
        tag(xml, "AMOUNT", amtStr);

        xml.append("<BATCHALLOCATIONS.LIST>");
        tag(xml, "GODOWNNAME", "Main Location");
        tag(xml, "BATCHNAME", "Primary Batch");
        tag(xml, "ACTUALQTY", qtyStr);
        tag(xml, "BILLEDQTY", qtyStr);
        tag(xml, "AMOUNT", amtStr);
        xml.append("</BATCHALLOCATIONS.LIST>");

        xml.append("<ACCOUNTINGALLOCATIONS.LIST>");
        tag(xml, "LEDGERNAME", accountingLedger);
        tag(xml, "ISDEEMEDPOSITIVE", deemedPositive ? "Yes" : "No");
        tag(xml, "AMOUNT", amtStr);
        xml.append("</ACCOUNTINGALLOCATIONS.LIST>");

        xml.append("</ALLINVENTORYENTRIES.LIST>");
    }

    private static void appendEnvelopeHeader(StringBuilder xml, String reportId, String companyName) {
        xml.append("<ENVELOPE>");
        xml.append("<HEADER>");
        tag(xml, "VERSION", "1");
        tag(xml, "TALLYREQUEST", "Import");
        tag(xml, "TYPE", "Data");
        tag(xml, "ID", reportId);
        xml.append("</HEADER>");
        xml.append("<BODY>");
        xml.append("<DESC>");
        if (companyName != null && !companyName.isBlank()) {
            xml.append("<STATICVARIABLES>");
            tag(xml, "SVCURRENTCOMPANY", companyName);
            xml.append("</STATICVARIABLES>");
        }
        xml.append("</DESC>");
        xml.append("<DATA>");
    }

    private static void appendEnvelopeFooter(StringBuilder xml) {
        xml.append("</DATA></BODY></ENVELOPE>");
    }

    private static void appendUnit(StringBuilder xml, String name, int decimalPlaces) {
        xml.append("<TALLYMESSAGE xmlns:UDF=\"TallyUDF\">");
        xml.append("<UNIT NAME=\"").append(escAttr(name)).append("\" ACTION=\"Create\">");
        tag(xml, "NAME", name);
        tag(xml, "ISSIMPLEUNIT", "Yes");
        tag(xml, "DECIMALPLACES", Integer.toString(decimalPlaces));
        xml.append("</UNIT></TALLYMESSAGE>");
    }

    private static void appendLedger(
            StringBuilder xml,
            String name,
            String parent,
            BigDecimal openingBalance,
            String contact,
            String location
    ) {
        xml.append("<TALLYMESSAGE xmlns:UDF=\"TallyUDF\">");
        xml.append("<LEDGER NAME=\"").append(escAttr(name)).append("\" ACTION=\"Create\">");
        tag(xml, "NAME", name);
        tag(xml, "PARENT", parent);
        if ("Sundry Debtors".equals(parent) || "Sundry Creditors".equals(parent)) {
            tag(xml, "ISBILLWISEON", "Yes");
        }
        if (openingBalance != null && openingBalance.compareTo(BigDecimal.ZERO) != 0) {
            tag(xml, "OPENINGBALANCE", openingBalance.setScale(2, RoundingMode.HALF_UP).toPlainString());
        }
        if (location != null && !location.isBlank()) {
            xml.append("<ADDRESS.LIST>");
            tag(xml, "ADDRESS", location);
            xml.append("</ADDRESS.LIST>");
        }
        if (contact != null && !contact.isBlank()) {
            tag(xml, "LEDGERPHONE", contact);
        }
        xml.append("</LEDGER></TALLYMESSAGE>");
    }

    private static void tag(StringBuilder xml, String name, String value) {
        xml.append('<').append(name).append('>').append(escXml(value)).append("</").append(name).append('>');
    }

    private static String escXml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }

    private static String escAttr(String s) {
        return escXml(s).replace("\"", "&quot;").replace("'", "&apos;");
    }

    private static String unescapeXml(String s) {
        return s.replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
                .replace("&amp;", "&");
    }

    private static int extractInt(Pattern pat, String text) {
        Matcher m = pat.matcher(text);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    public static boolean isBroiler(String orderType) {
        if (orderType == null) return false;
        String norm = orderType.trim().toLowerCase();
        return "broiler".equals(norm) || "boiler".equals(norm);
    }
}
