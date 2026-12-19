package com.pswied.zossen.ztrust.transaction;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;

@Component
public class MockTransferCatalog {

    private static final Map<String, TransferResource> TRANSFERS = Map.ofEntries(
            Map.entry("025093000001", transfer("025093000001", "alice", "BRANCH", "150.00", "LOW")),
            Map.entry("025101500002", transfer("025101500002", "branch_maker_02", "OPERATIONS", "500.00", "LOW")),
            Map.entry("024142000003", transfer("024142000003", "branch_maker_01", "BRANCH", "25.00", "LOW")),
            Map.entry("024164500004", transfer("024164500004", "eve", "RISK", "1200.00", "HIGH")),
            Map.entry("023080000005", transfer("023080000005", "branch_maker_02", "OPERATIONS", "100.00", "LOW")),
            Map.entry("023113000006", transfer("023113000006", "branch_maker_01", "BRANCH", "50000.00", "HIGH")),
            Map.entry("022180000007", transfer("022180000007", "risk_maker_01", "RISK", "200.00", "LOW")),
            Map.entry("022191500008", transfer("022191500008", "branch_maker_01", "BRANCH", "5000.00", "LOW"))
    );

    public Optional<TransferResource> findById(String transferId) {
        return Optional.ofNullable(TRANSFERS.get(transferId));
    }

    private static TransferResource transfer(String id, String owner, String department,
                                             String amount, String risk) {
        return new TransferResource(id, owner, department, new BigDecimal(amount), risk);
    }

    public record TransferResource(String id, String owner, String department, BigDecimal amount, String risk) {
    }
}
