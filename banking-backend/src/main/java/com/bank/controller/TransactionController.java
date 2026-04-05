package com.bank.controller;

import com.bank.dto.TransactionResponse;
import com.bank.dto.TransferRequest;
import com.bank.model.Account;
import com.bank.model.Transaction;
import com.bank.model.User;
import com.bank.repository.AccountRepository;
import com.bank.repository.TransactionRepository;
import com.bank.service.TransactionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/transaction")
@RequiredArgsConstructor
@Tag(name = "Transaction", description = "Transfer, history, and reversal — requires JWT")
@SecurityRequirement(name = "Bearer")
public class TransactionController {

    private final TransactionService transactionService;
    private final TransactionRepository transactionRepository;
    private final AccountRepository accountRepository;

    @Operation(summary = "Transfer money", description = "Transfer between two accounts with pessimistic locking and deadlock prevention")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Transfer completed"),
            @ApiResponse(responseCode = "400", description = "Same account or validation error"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Account is frozen"),
            @ApiResponse(responseCode = "404", description = "Account not found"),
            @ApiResponse(responseCode = "422", description = "Insufficient balance")
    })
    @PostMapping("/transfer")
    public ResponseEntity<TransactionResponse> transfer(@Valid @RequestBody TransferRequest request) {
        Transaction tx = transactionService.transfer(request);
        return ResponseEntity.ok(TransactionResponse.from(tx));
    }

    @Operation(summary = "Transaction history", description = "Get paginated transaction history for an account (supports ?page=0&size=20&sort=createdAt,desc)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "History retrieved"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Access denied — not account owner")
    })
    @GetMapping("/history/{accountNumber}")
    public ResponseEntity<Page<TransactionResponse>> getHistory(
            @PathVariable String accountNumber, Pageable pageable) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        User currentUser = (User) authentication.getPrincipal();

        if (currentUser.getRole() != User.Role.ADMIN) {
            List<Account> userAccounts = accountRepository.findByUserId(currentUser.getId());
            boolean isOwner = userAccounts.stream()
                    .anyMatch(account -> account.getAccountNumber().equals(accountNumber));
            if (!isOwner) {
                throw new AccessDeniedException("Access denied");
            }
        }

        Page<TransactionResponse> page = transactionService.getTransactionHistory(accountNumber, pageable)
                .map(TransactionResponse::from);
        return ResponseEntity.ok(page);
    }

    @Operation(summary = "Get transaction detail", description = "Get a single transaction by ID")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Transaction found"),
            @ApiResponse(responseCode = "400", description = "Transaction not found"),
            @ApiResponse(responseCode = "401", description = "Not authenticated")
    })
    @GetMapping("/{transactionId}")
    public ResponseEntity<TransactionResponse> getTransaction(@PathVariable UUID transactionId) {
        Transaction tx = transactionRepository.findById(transactionId)
                .orElseThrow(() -> new IllegalArgumentException("Transaction not found"));
        return ResponseEntity.ok(TransactionResponse.from(tx));
    }

    @Operation(summary = "Reverse transaction", description = "Reverse a completed transaction — ADMIN role only")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Transaction reversed"),
            @ApiResponse(responseCode = "400", description = "Transaction not found or already reversed"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Access denied — requires ADMIN role")
    })
    @PostMapping("/reverse/{transactionId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<TransactionResponse> reverse(@PathVariable UUID transactionId) {
        Transaction tx = transactionService.reverseTransaction(transactionId);
        return ResponseEntity.ok(TransactionResponse.from(tx));
    }
}
