package com.pswied.zossen.banking;

import com.pswied.zossen.banking.BankingDtos.AccountResponse;
import com.pswied.zossen.banking.BankingDtos.TransferActionRequest;
import com.pswied.zossen.banking.BankingDtos.TransferCreateRequest;
import com.pswied.zossen.banking.BankingDtos.TransferResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api")
public class MockBankingController {

    private final MockBankingService bankingService;

    public MockBankingController(MockBankingService bankingService) {
        this.bankingService = bankingService;
    }

    @GetMapping("/accounts")
    public List<AccountResponse> listAccounts() {
        return bankingService.listAccounts();
    }

    @GetMapping("/accounts/{accountId}")
    public AccountResponse getAccount(@PathVariable String accountId) {
        return bankingService.getAccount(accountId);
    }

    @GetMapping("/transfers")
    public List<TransferResponse> listTransfers() {
        return bankingService.listTransfers();
    }

    @PostMapping("/transfers")
    @ResponseStatus(HttpStatus.CREATED)
    public TransferResponse createTransfer(@RequestBody TransferCreateRequest request) {
        return bankingService.createTransfer(request);
    }

    @GetMapping("/transfers/{transferId}")
    public TransferResponse getTransfer(@PathVariable String transferId) {
        return bankingService.getTransfer(transferId);
    }

    @PostMapping("/transfers/{transferId}/approve")
    public TransferResponse approveTransfer(@PathVariable String transferId) {
        return bankingService.approveTransfer(transferId);
    }

    @PostMapping("/transfers/{transferId}/reject")
    public TransferResponse rejectTransfer(@PathVariable String transferId,
                                           @RequestBody TransferActionRequest request) {
        return bankingService.rejectTransfer(transferId, request);
    }
}
