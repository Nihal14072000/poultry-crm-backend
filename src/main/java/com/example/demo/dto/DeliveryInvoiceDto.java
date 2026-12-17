package com.example.demo.dto;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
public class DeliveryInvoiceDto {
    private Integer id;
    private Integer tripId;
    private Integer vendorDeliveryId;
    private Integer sellingPartyId;
    private String sellingPartyName;
    private String sellingPartyPhone;
    private String invoiceNumber;
    private BigDecimal totalBillAmount;
    private BigDecimal outstandingBalance;
    private BigDecimal amountReceived;
    private BigDecimal balanceDue;
    private String pdfPath;
    private Integer regenerationCount;
    private LocalDateTime updatedAt;
}
