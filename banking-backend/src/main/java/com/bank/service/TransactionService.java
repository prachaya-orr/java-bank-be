package com.bank.service;

import com.bank.dto.TransferRequest;
import com.bank.exception.AccountFrozenException;
import com.bank.exception.AccountNotFoundException;
import com.bank.exception.InsufficientBalanceException;
import com.bank.model.Account;
import com.bank.model.Account.AccountStatus;
import com.bank.model.Transaction;
import com.bank.model.Transaction.TransactionStatus;
import com.bank.model.Transaction.TransactionType;
import com.bank.repository.AccountRepository;
import com.bank.repository.TransactionRepository;
import com.bank.util.AuditLogger;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
@Slf4j
public class TransactionService {

    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final AuditLogger auditLogger;

    public TransactionService(
            AccountRepository accountRepository,
            TransactionRepository transactionRepository,
            @Autowired(required = false) KafkaTemplate<String, Object> kafkaTemplate,
            AuditLogger auditLogger) {
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.kafkaTemplate = kafkaTemplate;
        this.auditLogger = auditLogger;
    }

    @Transactional
    public Transaction transfer(TransferRequest request) {
        if (request.getFromAccountNumber().equals(request.getToAccountNumber())) {
            throw new IllegalArgumentException("Cannot transfer to the same account");
        }

        // Idempotency check: look up existing transaction by idempotencyKey before processing
        Optional<Transaction> existing = transactionRepository.findByIdempotencyKey(request.getIdempotencyKey());
        if (existing.isPresent()) {
            Transaction existingTx = existing.get();
            if (existingTx.getStatus() == TransactionStatus.COMPLETED) {
                // Already completed — return the same transaction (idempotent response)
                return existingTx;
            }
            if (existingTx.getStatus() == TransactionStatus.FAILED) {
                // Previous attempt failed — delete old record and retry
                transactionRepository.delete(existingTx);
                transactionRepository.flush();
            }
        }

        // Lock accounts in consistent order (by accountNumber) to prevent deadlock
        String first = request.getFromAccountNumber().compareTo(request.getToAccountNumber()) < 0
                ? request.getFromAccountNumber() : request.getToAccountNumber();
        String second = first.equals(request.getFromAccountNumber())
                ? request.getToAccountNumber() : request.getFromAccountNumber();

        Account firstAccount = accountRepository.findByAccountNumberForUpdate(first)
                .orElseThrow(() -> new AccountNotFoundException("Account not found: " + first));
        Account secondAccount = accountRepository.findByAccountNumberForUpdate(second)
                .orElseThrow(() -> new AccountNotFoundException("Account not found: " + second));

        Account fromAccount = first.equals(request.getFromAccountNumber()) ? firstAccount : secondAccount;
        Account toAccount = first.equals(request.getFromAccountNumber()) ? secondAccount : firstAccount;

        if (fromAccount.getStatus() == AccountStatus.FROZEN) {
            throw new AccountFrozenException("Source account is frozen");
        }
        if (toAccount.getStatus() == AccountStatus.FROZEN) {
            throw new AccountFrozenException("Destination account is frozen");
        }
        if (fromAccount.getBalance().compareTo(request.getAmount()) < 0) {
            throw new InsufficientBalanceException("Account does not have enough balance");
        }

        fromAccount.setBalance(fromAccount.getBalance().subtract(request.getAmount()));
        toAccount.setBalance(toAccount.getBalance().add(request.getAmount()));

        accountRepository.save(fromAccount);
        accountRepository.save(toAccount);

        Transaction transaction = Transaction.builder()
                .fromAccount(fromAccount)
                .toAccount(toAccount)
                .amount(request.getAmount())
                .type(TransactionType.TRANSFER)
                .status(TransactionStatus.COMPLETED)
                .description(request.getDescription())
                .referenceNumber(UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase())
                .idempotencyKey(request.getIdempotencyKey())
                .build();

        Transaction saved = transactionRepository.save(transaction);

        // Send event to Kafka
        if (kafkaTemplate != null) {
            kafkaTemplate.send("transaction-events", saved.getReferenceNumber(), Map.of(
                    "transactionId", saved.getId().toString(),
                    "type", saved.getType().name(),
                    "amount", saved.getAmount().toString(),
                    "from", fromAccount.getAccountNumber(),
                    "to", toAccount.getAccountNumber()
            )).whenComplete((result, ex) -> {
                if (ex != null) {
                    log.error("Failed to send transaction event to Kafka: {}", ex.getMessage());
                } else {
                    log.info("Transaction event sent to Kafka: {}", saved.getReferenceNumber());
                }
            });
        }

        auditLogger.log(fromAccount.getUser().getId().toString(), "TRANSFER",
                "Transferred " + request.getAmount() + " from " + fromAccount.getAccountNumber()
                        + " to " + toAccount.getAccountNumber());

        return saved;
    }

    public Page<Transaction> getTransactionHistory(String accountNumber, Pageable pageable) {
        return transactionRepository.findByAccountNumber(accountNumber, pageable);
    }

    @Transactional
    public Transaction reverseTransaction(UUID transactionId) {
        Transaction original = transactionRepository.findById(transactionId)
                .orElseThrow(() -> new IllegalArgumentException("Transaction not found"));

        if (original.getStatus() == TransactionStatus.REVERSED) {
            throw new IllegalArgumentException("Transaction already reversed");
        }
        if (original.getStatus() != TransactionStatus.COMPLETED) {
            throw new IllegalArgumentException("Only completed transactions can be reversed");
        }

        // Lock in consistent order
        String fromNum = original.getFromAccount().getAccountNumber();
        String toNum = original.getToAccount().getAccountNumber();
        String first = fromNum.compareTo(toNum) < 0 ? fromNum : toNum;
        String second = first.equals(fromNum) ? toNum : fromNum;

        Account firstAccount = accountRepository.findByAccountNumberForUpdate(first)
                .orElseThrow(() -> new AccountNotFoundException("Account not found: " + first));
        Account secondAccount = accountRepository.findByAccountNumberForUpdate(second)
                .orElseThrow(() -> new AccountNotFoundException("Account not found: " + second));

        Account fromAccount = first.equals(fromNum) ? firstAccount : secondAccount;
        Account toAccount = first.equals(fromNum) ? secondAccount : firstAccount;

        // Balance check: toAccount must have enough balance to give back
        if (toAccount.getBalance().compareTo(original.getAmount()) < 0) {
            auditLogger.log("ADMIN", "REVERSAL_FAILED",
                    "Reversal of transaction " + original.getReferenceNumber()
                            + " failed: insufficient balance in destination account "
                            + toAccount.getAccountNumber());
            throw new InsufficientBalanceException(
                    "Insufficient balance in destination account for reversal");
        }

        // Reverse: add back to fromAccount, subtract from toAccount
        toAccount.setBalance(toAccount.getBalance().subtract(original.getAmount()));
        fromAccount.setBalance(fromAccount.getBalance().add(original.getAmount()));

        accountRepository.save(fromAccount);
        accountRepository.save(toAccount);

        original.setStatus(TransactionStatus.REVERSED);
        transactionRepository.save(original);

        Transaction reversal = Transaction.builder()
                .fromAccount(toAccount)
                .toAccount(fromAccount)
                .amount(original.getAmount())
                .type(TransactionType.TRANSFER)
                .status(TransactionStatus.COMPLETED)
                .description("Reversal of " + original.getReferenceNumber())
                .referenceNumber(UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase())
                .build();

        Transaction saved = transactionRepository.save(reversal);

        auditLogger.log("ADMIN", "REVERSAL", "Reversed transaction " + original.getReferenceNumber());

        return saved;
    }
}
