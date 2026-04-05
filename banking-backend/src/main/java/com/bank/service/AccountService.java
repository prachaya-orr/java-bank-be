package com.bank.service;

import com.bank.exception.AccountFrozenException;
import com.bank.exception.AccountNotFoundException;
import com.bank.model.Account;
import com.bank.model.Account.AccountStatus;
import com.bank.model.Account.AccountType;
import com.bank.model.User;
import com.bank.repository.AccountRepository;
import com.bank.util.AuditLogger;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@Slf4j
public class AccountService {

    private final AccountRepository accountRepository;
    private final AuditLogger auditLogger;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final SecureRandom random = new SecureRandom();

    public AccountService(
            AccountRepository accountRepository,
            AuditLogger auditLogger,
            @Autowired(required = false) KafkaTemplate<String, Object> kafkaTemplate) {
        this.accountRepository = accountRepository;
        this.auditLogger = auditLogger;
        this.kafkaTemplate = kafkaTemplate;
    }

    @Transactional
    public Account createAccount(User user, AccountType type) {
        Account account = Account.builder()
                .accountNumber(generateAccountNumber())
                .accountType(type)
                .user(user)
                .balance(BigDecimal.ZERO)
                .status(AccountStatus.ACTIVE)
                .build();
        Account saved = accountRepository.save(account);
        auditLogger.log(user.getId().toString(), "ACCOUNT_CREATED", "Account " + saved.getAccountNumber());
        return saved;
    }

    public Account getAccountByNumber(String accountNumber) {
        return accountRepository.findByAccountNumber(accountNumber)
                .orElseThrow(() -> new AccountNotFoundException("Account not found: " + accountNumber));
    }

    public List<Account> getAccountsByUser(UUID userId) {
        return accountRepository.findByUserId(userId);
    }

    @Transactional
    public Account deposit(String accountNumber, BigDecimal amount) {
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Deposit amount must be positive");
        }
        Account account = accountRepository.findByAccountNumberForUpdate(accountNumber)
                .orElseThrow(() -> new AccountNotFoundException("Account not found: " + accountNumber));

        if (account.getStatus() == AccountStatus.FROZEN) {
            throw new AccountFrozenException("Account is frozen: " + accountNumber);
        }

        account.setBalance(account.getBalance().add(amount));
        Account saved = accountRepository.save(account);

        if (kafkaTemplate != null) {
            kafkaTemplate.send("transaction-events", accountNumber, Map.of(
                    "type", "DEPOSIT",
                    "account", accountNumber,
                    "amount", amount.toString(),
                    "newBalance", saved.getBalance().toString()
            )).whenComplete((result, ex) -> {
                if (ex != null) {
                    log.error("Failed to send deposit event to Kafka: {}", ex.getMessage());
                } else {
                    log.info("Deposit event sent to Kafka: {} +{}", accountNumber, amount);
                }
            });
        }

        auditLogger.log(account.getUser().getId().toString(), "DEPOSIT",
                "Deposited " + amount + " to " + accountNumber);
        return saved;
    }

    @Transactional
    public void freeze(String accountNumber) {
        Account account = accountRepository.findByAccountNumberForUpdate(accountNumber)
                .orElseThrow(() -> new AccountNotFoundException("Account not found: " + accountNumber));
        account.setStatus(AccountStatus.FROZEN);
        accountRepository.save(account);
        auditLogger.log(account.getUser().getId().toString(), "ACCOUNT_FROZEN", "Account " + accountNumber);
    }

    private String generateAccountNumber() {
        String number;
        do {
            number = String.format("%010d", Math.abs(random.nextLong()) % 10_000_000_000L);
        } while (accountRepository.findByAccountNumber(number).isPresent());
        return number;
    }
}
