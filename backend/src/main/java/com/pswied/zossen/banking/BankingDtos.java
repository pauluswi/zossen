package com.pswied.zossen.banking;

import java.math.BigDecimal;
import java.time.Instant;

public final class BankingDtos {

    private BankingDtos() {
    }

    public record AccountResponse(String id, String owner, String department,
                                  String currency, BigDecimal balance) {
    }

    public record TransferCreateRequest(String sourceAccountId, String destinationAccountId,
                                        BigDecimal amount, String description) {
    }

    public record TransferActionRequest(String reason) {
    }

    public record TransferResponse(String id, String owner, String department,
                                   String type, BigDecimal amount, String risk, String status,
                                   String createdBy, Instant createdAt, String description,
                                   String sourceAccountId, String destinationAccountId) {
    }
}
