package com.pswied.zossen.banking;

import com.pswied.zossen.banking.BankingDtos.AccountResponse;
import com.pswied.zossen.banking.BankingDtos.TransferCreateRequest;
import com.pswied.zossen.banking.BankingDtos.TransferResponse;
import com.pswied.zossen.ztrust.gateway.ZTrustSecurityGateway;
import com.pswied.zossen.ztrust.transaction.MockAccountCatalog;
import com.pswied.zossen.ztrust.transaction.MockAccountCatalog.BankAccount;
import com.pswied.zossen.ztrust.transaction.MockTransferCatalog;
import com.pswied.zossen.ztrust.transaction.MockTransferCatalog.TransferResource;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import static com.pswied.zossen.banking.BankingDtos.TransferActionRequest;

@Service
public class MockBankingService {

    private final MockAccountCatalog accountCatalog;
    private final MockTransferCatalog transferCatalog;
    private final ZTrustSecurityGateway securityGateway;

    public MockBankingService(MockAccountCatalog accountCatalog, MockTransferCatalog transferCatalog,
                              ZTrustSecurityGateway securityGateway) {
        this.accountCatalog = accountCatalog;
        this.transferCatalog = transferCatalog;
        this.securityGateway = securityGateway;
    }

    public List<AccountResponse> listAccounts() {
        securityGateway.authorizeBankingCollection("accounts:read", "/api/accounts");
        String owner = currentUsername();
        return accountCatalog.findByOwner(owner).stream().map(MockBankingService::accountResponse).toList();
    }

    public AccountResponse getAccount(String accountId) {
        BankAccount account = accountCatalog.findById(accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));
        securityGateway.authorizeAccountRead(account.owner(), account.department(), account.id());
        return accountResponse(account);
    }

    public List<TransferResponse> listTransfers() {
        securityGateway.authorizeBankingCollection("transfers:read", "/api/transfers");
        String subject = currentUsername();
        String department = currentDepartment();
        boolean administrator = currentRoles().contains("ROLE_BANK_ADMIN") ||
                currentRoles().contains("ROLE_ADMIN");
        return transferCatalog.findAll().stream()
                .filter(transfer -> "PENDING".equals(transfer.status()))
                .filter(transfer -> administrator || transfer.owner().equals(subject) ||
                        transfer.department().equals(department))
                .map(MockBankingService::transferResponse)
                .toList();
    }

    public TransferResponse getTransfer(String transferId) {
        TransferResource transfer = findTransfer(transferId);
        securityGateway.authorizeTransferRead(transfer.owner(), transfer.department(), transfer.id());
        return transferResponse(transfer);
    }

    public TransferResponse createTransfer(TransferCreateRequest request) {
        if (request == null || request.sourceAccountId() == null || request.destinationAccountId() == null ||
                request.amount() == null || request.description() == null || request.description().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Transfer fields are required");
        }
        if (request.amount().compareTo(BigDecimal.ZERO) <= 0 ||
                request.sourceAccountId().equals(request.destinationAccountId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Transfer amount or accounts are invalid");
        }

        BankAccount source = accountCatalog.findById(request.sourceAccountId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Source account not found"));
        BankAccount destination = accountCatalog.findById(request.destinationAccountId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Destination account not found"));
        if (source.balance().compareTo(request.amount()) < 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Insufficient mock account balance");
        }
        securityGateway.authorizeTransferCreation(source.owner(), source.department());
        TransferResource transfer = transferCatalog.create(currentUsername(), source.department(),
                source.id(), destination.id(), request.amount(), request.description().trim());
        return transferResponse(transfer);
    }

    public synchronized TransferResponse approveTransfer(String transferId) {
        TransferResource transfer = requirePendingTransfer(transferId);
        if (transfer.sourceAccountId() != null) {
            BankAccount source = accountCatalog.findById(transfer.sourceAccountId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Source account is unavailable"));
            if (source.balance().compareTo(transfer.amount()) < 0) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Insufficient mock account balance at approval time");
            }
        }
        securityGateway.approveApiTransfer(transfer.id());
        if (transfer.sourceAccountId() != null && transfer.destinationAccountId() != null) {
            accountCatalog.transfer(transfer.sourceAccountId(), transfer.destinationAccountId(), transfer.amount());
        }
        return transferResponse(transferCatalog.updateStatus(transferId, "APPROVED", null));
    }

    public synchronized TransferResponse rejectTransfer(String transferId, TransferActionRequest request) {
        TransferResource transfer = requirePendingTransfer(transferId);
        if (request == null || request.reason() == null || request.reason().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Rejection reason is required");
        }
        securityGateway.rejectTransaction(transfer.id());
        return transferResponse(transferCatalog.updateStatus(transferId, "REJECTED", request.reason().trim()));
    }

    private TransferResource requirePendingTransfer(String transferId) {
        TransferResource transfer = findTransfer(transferId);
        if (!"PENDING".equals(transfer.status())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Transfer is no longer pending");
        }
        return transfer;
    }

    private TransferResource findTransfer(String transferId) {
        return transferCatalog.findById(transferId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Transfer not found"));
    }

    private static AccountResponse accountResponse(BankAccount account) {
        return new AccountResponse(account.id(), account.owner(), account.department(),
                account.currency(), account.balance());
    }

    private static TransferResponse transferResponse(TransferResource transfer) {
        return new TransferResponse(transfer.id(), transfer.owner(), transfer.department(), transfer.type(),
                transfer.amount(), transfer.risk(), transfer.status(), transfer.createdBy(), transfer.createdAt(),
                transfer.description(), transfer.sourceAccountId(), transfer.destinationAccountId());
    }

    private static String currentUsername() {
        return currentAuthentication().getName();
    }

    private static String currentDepartment() {
        return ((Jwt) currentAuthentication().getPrincipal()).getClaimAsString("department");
    }

    private static Set<String> currentRoles() {
        return currentAuthentication().getAuthorities().stream()
                .map(Object::toString)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    private static Authentication currentAuthentication() {
        return SecurityContextHolder.getContext().getAuthentication();
    }
}
