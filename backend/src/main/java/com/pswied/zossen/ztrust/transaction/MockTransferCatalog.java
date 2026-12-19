package com.pswied.zossen.ztrust.transaction;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class MockTransferCatalog {

    private final Map<String, TransferResource> transfers = new ConcurrentHashMap<>();

    public MockTransferCatalog() {
        addSeed("025093000001", "alice", "BRANCH", "150.00", "LOW",
                "ADJUSTMENT", "user_ops_01", "Manual adjustment for failed ATM withdrawal.");
        addSeed("025101500002", "branch_maker_02", "OPERATIONS", "500.00", "LOW",
                "REFUND", "user_ops_02", "Customer complaint ref: C-123. Double charge.");
        addSeed("024142000003", "branch_maker_01", "BRANCH", "25.00", "LOW",
                "FEE_OVERRIDE", "user_ops_01", "Waiving monthly fee for VIP customer.");
        addSeed("024164500004", "eve", "RISK", "1200.00", "HIGH",
                "RECON_WRITE_OFF", "user_ops_03", "Unrecoverable amount from reconciliation mismatch.");
        addSeed("023080000005", "branch_maker_02", "OPERATIONS", "100.00", "LOW",
                "REVERSAL", "user_ops_02", "Incorrect transaction posted.");
        addSeed("023113000006", "branch_maker_01", "BRANCH", "50000.00", "HIGH",
                "LIMIT_OVERRIDE", "user_ops_01", "Urgent corporate transfer, one-time limit increase.");
        addSeed("022180000007", "risk_maker_01", "RISK", "200.00", "LOW",
                "ADJUSTMENT", "user_ops_03", "System error correction.");
        addSeed("022191500008", "branch_maker_01", "BRANCH", "5000.00", "LOW",
                "REFUND", "user_ops_01", "Product return refund.");
    }

    public Optional<TransferResource> findById(String transferId) {
        return Optional.ofNullable(transfers.get(transferId));
    }

    public List<TransferResource> findAll() {
        return transfers.values().stream()
                .sorted(Comparator.comparing(TransferResource::createdAt).reversed())
                .toList();
    }

    public synchronized TransferResource create(String owner, String department, String sourceAccountId,
                                                String destinationAccountId, BigDecimal amount,
                                                String description) {
        String id = "TRF-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        TransferResource transfer = new TransferResource(id, owner, department, amount,
                amount.compareTo(new BigDecimal("10000.00")) >= 0 ? "HIGH" : "LOW",
                "TRANSFER", owner, Instant.now(), description, sourceAccountId,
                destinationAccountId, "PENDING");
        transfers.put(id, transfer);
        return transfer;
    }

    public synchronized TransferResource updateStatus(String transferId, String status, String note) {
        TransferResource transfer = transfers.get(transferId);
        if (transfer == null) {
            return null;
        }
        String description = note == null || note.isBlank()
                ? transfer.description()
                : transfer.description() + " Decision note: " + note;
        TransferResource updated = new TransferResource(transfer.id(), transfer.owner(), transfer.department(),
                transfer.amount(), transfer.risk(), transfer.type(), transfer.createdBy(), transfer.createdAt(),
                description, transfer.sourceAccountId(), transfer.destinationAccountId(), status);
        transfers.put(transferId, updated);
        return updated;
    }

    private void addSeed(String id, String owner, String department, String amount, String risk,
                         String type, String createdBy, String description) {
        transfers.put(id, new TransferResource(id, owner, department, new BigDecimal(amount), risk,
                type, createdBy, Instant.parse("2026-01-25T09:30:00Z"), description, null, null, "PENDING"));
    }

    public record TransferResource(String id, String owner, String department, BigDecimal amount,
                                   String risk, String type, String createdBy, Instant createdAt,
                                   String description, String sourceAccountId, String destinationAccountId,
                                   String status) {
    }
}
