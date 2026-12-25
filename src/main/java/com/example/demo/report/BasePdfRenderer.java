package com.example.demo.report;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.core.io.ClassPathResource;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.format.DateTimeFormatter;

/**
 * Template-method base class for OpenPDF report renderers.
 * Subclasses define page geometry and document content while reusing
 * common styling, logo loading, table cell builders, and Indian formatting.
 */
public abstract class BasePdfRenderer<P> {
    protected static final Color HEADER_BLUE = new Color(155, 194, 214);
    protected static final Color SUMMARY_BLUE = new Color(189, 215, 230);
    protected static final Color SECTION_BG = new Color(235, 243, 248);
    protected static final Color BORDER_COLOR = new Color(30, 41, 59);
    protected static final Color BRAND_BLUE = new Color(29, 78, 137);
    protected static final Color SUBTITLE_GREEN = new Color(22, 101, 52);

    protected static final Font COMPANY_FONT = new Font(Font.HELVETICA, 10.5f, Font.BOLD, BRAND_BLUE);
    protected static final Font ADDRESS_FONT = new Font(Font.HELVETICA, 8.5f, Font.NORMAL, Color.BLACK);
    protected static final Font REPORT_TITLE_FONT = new Font(Font.HELVETICA, 14, Font.NORMAL, Color.BLACK);
    protected static final Font SUBTITLE_GREEN_FONT = new Font(Font.HELVETICA, 9.5f, Font.BOLD, SUBTITLE_GREEN);
    protected static final Font MONOGRAM_FONT = new Font(Font.HELVETICA, 13, Font.BOLD, BRAND_BLUE);
    protected static final Font SECTION_FONT = new Font(Font.HELVETICA, 9.5f, Font.BOLD, BRAND_BLUE);
    protected static final Font COL_HEADER_FONT = new Font(Font.HELVETICA, 8.5f, Font.BOLD, Color.BLACK);
    protected static final Font CELL_FONT = new Font(Font.HELVETICA, 8.5f, Font.NORMAL, Color.BLACK);
    protected static final Font CELL_BOLD_FONT = new Font(Font.HELVETICA, 8.5f, Font.BOLD, Color.BLACK);
    protected static final DateTimeFormatter REPORT_DATE_FMT = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    public final byte[] render(P payload) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            float[] margins = margins();
            Document doc = new Document(pageSize(), margins[0], margins[1], margins[2], margins[3]);
            PdfWriter.getInstance(doc, out);
            doc.open();
            writeDocument(doc, payload);
            doc.close();
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to render " + reportName(), ex);
        }
    }

    protected Rectangle pageSize() {
        return PageSize.A4;
    }

    protected float[] margins() {
        return new float[]{20f, 20f, 20f, 20f};
    }

    protected abstract String reportName();

    protected abstract void writeDocument(Document doc, P payload) throws Exception;

    protected void addCompanyBanner(
            PdfPTable table,
            String companyName,
            String companyAddress,
            String companyLogoPath,
            int logoColspan,
            int infoColspan,
            float maxLogoWidth,
            float maxLogoHeight
    ) {
        PdfPCell logoCell = new PdfPCell();
        logoCell.setColspan(logoColspan);
        logoCell.setHorizontalAlignment(Element.ALIGN_CENTER);
        logoCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        logoCell.setPadding(8);
        logoCell.setBorderColor(BORDER_COLOR);
        logoCell.setBorderWidth(0.8f);

        Image logo = tryLoadLogo(companyLogoPath);
        if (logo != null) {
            if (companyLogoPath == null || companyLogoPath.isBlank()) {
                logoCell.setBackgroundColor(new Color(22, 42, 33));
            }
            logo.scaleToFit(maxLogoWidth, maxLogoHeight);
            logo.setAlignment(Element.ALIGN_CENTER);
            logoCell.addElement(logo);
        } else {
            Paragraph monogram = new Paragraph(safe(companyName), MONOGRAM_FONT);
            monogram.setAlignment(Element.ALIGN_CENTER);
            logoCell.addElement(monogram);
        }
        table.addCell(logoCell);

        PdfPCell infoCell = new PdfPCell();
        infoCell.setColspan(infoColspan);
        infoCell.setBackgroundColor(HEADER_BLUE);
        infoCell.setHorizontalAlignment(Element.ALIGN_CENTER);
        infoCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        infoCell.setPadding(10);
        infoCell.setBorderColor(BORDER_COLOR);
        infoCell.setBorderWidth(0.8f);

        Paragraph company = new Paragraph(safe(companyName), COMPANY_FONT);
        company.setAlignment(Element.ALIGN_CENTER);
        company.setSpacingAfter(4);
        infoCell.addElement(company);

        if (companyAddress != null && !companyAddress.isBlank()) {
            Paragraph addr = new Paragraph(companyAddress, ADDRESS_FONT);
            addr.setAlignment(Element.ALIGN_CENTER);
            infoCell.addElement(addr);
        }
        table.addCell(infoCell);
    }

    protected PdfPCell styledCell(String text, int align, Color bg, Font font) {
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

    protected void addSectionBanner(PdfPTable table, String title, int colspan) {
        PdfPCell c = styledCell(title, Element.ALIGN_LEFT, SECTION_BG, SECTION_FONT);
        c.setColspan(colspan);
        c.setPaddingTop(5);
        c.setPaddingBottom(5);
        table.addCell(c);
    }

    protected void addKeyVal(PdfPTable table, String key, String val) {
        table.addCell(styledCell(key, Element.ALIGN_LEFT, SECTION_BG, CELL_BOLD_FONT));
        table.addCell(styledCell(val, Element.ALIGN_LEFT, Color.WHITE, CELL_FONT));
    }

    protected static Image tryLoadLogo(String pathStr) {
        if (pathStr != null && !pathStr.isBlank()) {
            try {
                Path p = Paths.get(pathStr.trim());
                if (Files.isRegularFile(p)) {
                    return Image.getInstance(Files.readAllBytes(p));
                }
            } catch (Exception ignored) {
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
        }
        return null;
    }

    protected static boolean isBroilerOrder(String orderType) {
        if (orderType == null) {
            return false;
        }
        String norm = orderType.trim().toLowerCase();
        return "broiler".equals(norm) || "boiler".equals(norm);
    }

    protected static String formatIndian(BigDecimal value, int decimals) {
        BigDecimal safe = (value == null ? BigDecimal.ZERO : value).setScale(decimals, RoundingMode.HALF_UP);
        boolean negative = safe.signum() < 0;
        String plain = safe.abs().toPlainString();
        int dotIdx = plain.indexOf('.');
        String intPart = dotIdx >= 0 ? plain.substring(0, dotIdx) : plain;
        String fracPart = dotIdx >= 0 ? plain.substring(dotIdx) : "";
        return (negative ? "-" : "") + groupIndianDigits(intPart) + fracPart;
    }

    protected static String formatInteger(int value) {
        return formatLong(value);
    }

    protected static String formatLong(long value) {
        boolean negative = value < 0;
        String digits = Long.toString(Math.abs(value));
        return (negative ? "-" : "") + groupIndianDigits(digits);
    }

    protected static String safe(String val) {
        return val == null || val.isBlank() ? "—" : val.trim();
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
