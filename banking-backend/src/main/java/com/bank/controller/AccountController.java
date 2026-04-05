package com.bank.controller;

import com.bank.dto.AccountResponse;
import com.bank.dto.CreateAccountRequest;
import com.bank.dto.DepositRequest;
import com.bank.model.Account.AccountType;
import com.bank.model.User;
import com.bank.service.AccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/account")
@RequiredArgsConstructor
@Tag(name = "Account", description = "Account management — requires JWT")
@SecurityRequirement(name = "Bearer")
public class AccountController {

    private final AccountService accountService;

    @Operation(summary = "Get my accounts", description = "List all accounts belonging to the authenticated user")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Accounts retrieved"),
            @ApiResponse(responseCode = "401", description = "Not authenticated")
    })
    @GetMapping("/my-accounts")
    public ResponseEntity<List<AccountResponse>> getMyAccounts(@AuthenticationPrincipal User user) {
        List<AccountResponse> accounts = accountService.getAccountsByUser(user.getId())
                .stream().map(AccountResponse::from).toList();
        return ResponseEntity.ok(accounts);
    }

    @Operation(summary = "Get account detail", description = "Get account information by account number")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Account found"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "404", description = "Account not found")
    })
    @GetMapping("/{accountNumber}")
    public ResponseEntity<AccountResponse> getAccount(@PathVariable String accountNumber) {
        return ResponseEntity.ok(AccountResponse.from(accountService.getAccountByNumber(accountNumber)));
    }

    @Operation(summary = "Create account", description = "Create a new bank account (SAVINGS, CURRENT, or FIXED_DEPOSIT)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Account created"),
            @ApiResponse(responseCode = "400", description = "Invalid account type"),
            @ApiResponse(responseCode = "401", description = "Not authenticated")
    })
    @PostMapping("/create")
    public ResponseEntity<AccountResponse> createAccount(
            @AuthenticationPrincipal User user,
            @Valid @RequestBody CreateAccountRequest request) {
        AccountType type = AccountType.valueOf(request.getAccountType());
        return ResponseEntity.ok(AccountResponse.from(accountService.createAccount(user, type)));
    }

    @Operation(summary = "Deposit", description = "Deposit money into an account (must be ACTIVE)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Deposit successful"),
            @ApiResponse(responseCode = "400", description = "Invalid amount"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Account is frozen"),
            @ApiResponse(responseCode = "404", description = "Account not found")
    })
    @PostMapping("/{accountNumber}/deposit")
    public ResponseEntity<AccountResponse> deposit(
            @PathVariable String accountNumber,
            @Valid @RequestBody DepositRequest request) {
        return ResponseEntity.ok(AccountResponse.from(accountService.deposit(accountNumber, request.getAmount())));
    }
}
