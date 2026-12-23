package com.example.demo.dto;

import java.util.List;

public final class PartyMergeDtos {
    private PartyMergeDtos() {
    }

    public record PartyMergeRequest(
            Integer sourcePartyId,
            Integer targetPartyId
    ) {
    }

    public record CollidingTripSummary(
            Integer tripId,
            String tripNumber,
            String tripDate
    ) {
    }

    public record PartyMergePreviewResponse(
            String partyType,
            Integer sourcePartyId,
            String sourcePartyName,
            String sourceContact,
            String sourceLocation,
            Integer sourceOutstanding,
            Integer targetPartyId,
            String targetPartyName,
            String targetContact,
            String targetLocation,
            Integer targetOutstanding,
            long plannedRelationsToMigrate,
            long actualRecordsToMigrate,
            long ordersToMigrate,
            long paymentsToMigrate,
            long expensesToMigrate,
            long settlementsToMigrate,
            long invoicesToMigrate,
            long layerTransactionsToMigrate,
            long collidingTripsCount,
            List<CollidingTripSummary> collidingTrips,
            long collidingOrdersToSoftDelete,
            long collidingPaymentsToSoftDelete
    ) {
    }

    public record PartyMergeExecuteResponse(
            String partyType,
            Integer sourcePartyId,
            String sourcePartyName,
            Integer targetPartyId,
            String targetPartyName,
            Integer preservedOutstanding,
            int collidingTripsHandled,
            int migratedTripRelations,
            int migratedOrders,
            int migratedActualRecords,
            int migratedPayments,
            int migratedExpenses,
            int migratedSettlements,
            int migratedInvoices,
            int migratedLayerTransactions,
            int softDeletedCollidingRecords
    ) {
    }
}
