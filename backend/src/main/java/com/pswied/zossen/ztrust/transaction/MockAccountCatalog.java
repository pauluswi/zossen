package com.pswied.zossen.ztrust.transaction;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class MockAccountCatalog {

    private final Map<String, BankAccount> accounts = new ConcurrentHashMap<>(Map.of(
            "ACC-ALICE-001", account("ACC-ALICE-001", "alice", "BRANCH", "25000.00"),
            "ACC-BOB-001", account("ACC-BOB-001", "bob", "OPERATIONS", "35000.00"),
            "ACC-CHARLIE-001", account("ACC-CHARLIE-001", "charlie", "COMPLIANCE", "60000.00"),
            "ACC-DAVID-001", account("ACC-DAVID-001", "david", "IT_SECURITY", "100000.00"),
            "ACC-EVE-001", account("ACC-EVE-001", "eve", "RISK", "8000.00")
    ));

    public Optional<BankAccount> findById(String accountId) {
        return Optional.ofNullable(accounts.get(accountId));
    }

    public List<BankAccount> findByOwner(String owner) {
        return accounts.values().stream()
                .filter(account -> account.owner().equals(owner))
                .sorted(Comparator.comparing(BankAccount::id))
                .toList();
    }

    public synchronized void transfer(String sourceId, String destinationId, BigDecimal amount) {
        BankAccount source = accounts.get(sourceId);
        BankAccount destination = accounts.get(destinationId);
        if (source == null || destination == null || source.balance().compareTo(amount) < 0) {
            throw new IllegalStateException("Mock account balances changed before transfer execution");
        }
        accounts.put(sourceId, source.withBalance(source.balance().subtract(amount)));
        accounts.put(destinationId, destination.withBalance(destination.balance().add(amount)));
    }

    private static BankAccount account(String id, String owner, String department, String balance) {
        return new BankAccount(id, owner, department, "EUR", new BigDecimal(balance));
    }

    public record BankAccount(String id, String owner, String department, String currency, BigDecimal balance) {
        public BankAccount withBalance(BigDecimal updatedBalance) {
            return new BankAccount(id, owner, department, currency, updatedBalance);
        }
    }
}
