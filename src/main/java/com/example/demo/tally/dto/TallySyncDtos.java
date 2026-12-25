package com.example.demo.tally.dto;

import java.time.LocalDateTime;
import java.util.List;

public final class TallySyncDtos {
    private TallySyncDtos() {}

    public record TallyConfigDto(
            String companyName,
            String salesLedger,
            String purchaseLedger,
            String cashLedger,
            String bankLedger
    ) {}

    public record TallySyncErrorItem(
            String entityType,
            Integer entityId,
            String remoteId,
            String voucherType,
            String errorMessage,
            LocalDateTime syncedAt
    ) {}

    public record TallySyncStatusResponse(
            TallyConfigDto config,
            long totalPurchases,
            long totalSales,
            long totalPayments,
            long totalExpenses,
            long syncedCount,
            long failedCount,
            long pendingCount,
            List<TallySyncErrorItem> recentErrors
    ) {}

    public record TallyBatchEntityRef(
            String entityType,
            Integer entityId,
            String remoteId,
            String voucherType
    ) {}

    public record TallyVoucherBatchResponse(
            String xml,
            int voucherCount,
            boolean hasMore,
            List<TallyBatchEntityRef> entities
    ) {}

    public record TallyAckRequest(
            List<TallyBatchEntityRef> entities,
            String tallyResponseXml,
            String transportError
    ) {}

    public record TallyAckResultResponse(
            int created,
            int altered,
            int errors,
            String lineError,
            long remainingPending
    ) {}
}
