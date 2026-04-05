package com.bank.service;

import com.bank.dto.TransferRequest;
import com.bank.exception.InsufficientBalanceException;
import com.bank.model.Account;
import com.bank.model.Account.AccountStatus;
import com.bank.model.Transaction;
import com.bank.repository.AccountRepository;
import com.bank.repository.TransactionRepository;
import com.bank.util.AuditLogger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TransactionServiceTest {

    @Mock private AccountRepository accountRepository;
    @Mock private TransactionRepository transactionRepository;
    @Mock private KafkaTemplate<String, Object> kafkaTemplate;
    @Mock private AuditLogger auditLogger;

    @InjectMocks
    private TransactionService transactionService;

    private Account createAccount(String number, BigDecimal balance) {
        var user = com.bank.model.User.builder().id(UUID.randomUUID()).username("user").build();
        return Account.builder()
                .id(UUID.randomUUID())
                .accountNumber(number)
                .balance(balance)
                .status(AccountStatus.ACTIVE)
                .user(user)
                .build();
    }

    @Test
    void testTransfer_success() {
        Account from = createAccount("1000000001", new BigDecimal("5000.00"));
        Account to = createAccount("1000000002", new BigDecimal("1000.00"));

        when(transactionRepository.findByIdempotencyKey(anyString())).thenReturn(Optional.empty());
        when(accountRepository.findByAccountNumberForUpdate("1000000001")).thenReturn(Optional.of(from));
        when(accountRepository.findByAccountNumberForUpdate("1000000002")).thenReturn(Optional.of(to));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> {
            Transaction tx = inv.getArgument(0);
            tx.setId(UUID.randomUUID());
            return tx;
        });
        when(kafkaTemplate.send(anyString(), anyString(), any())).thenReturn(CompletableFuture.completedFuture(null));

        TransferRequest request = new TransferRequest();
        request.setFromAccountNumber("1000000001");
        request.setToAccountNumber("1000000002");
        request.setAmount(new BigDecimal("2000.00"));
        request.setDescription("Test transfer");
        request.setIdempotencyKey("test-key-001");

        Transaction result = transactionService.transfer(request);

        assertNotNull(result);
        assertEquals(new BigDecimal("3000.00"), from.getBalance());
        assertEquals(new BigDecimal("3000.00"), to.getBalance());
        assertEquals(Transaction.TransactionStatus.COMPLETED, result.getStatus());
        assertEquals("test-key-001", result.getIdempotencyKey());
    }

    @Test
    void testTransfer_insufficientBalance_throwsException() {
        Account from = createAccount("1000000001", new BigDecimal("100.00"));
        Account to = createAccount("1000000002", new BigDecimal("1000.00"));

        when(transactionRepository.findByIdempotencyKey(anyString())).thenReturn(Optional.empty());
        when(accountRepository.findByAccountNumberForUpdate("1000000001")).thenReturn(Optional.of(from));
        when(accountRepository.findByAccountNumberForUpdate("1000000002")).thenReturn(Optional.of(to));

        TransferRequest request = new TransferRequest();
        request.setFromAccountNumber("1000000001");
        request.setToAccountNumber("1000000002");
        request.setAmount(new BigDecimal("5000.00"));
        request.setIdempotencyKey("test-key-002");

        assertThrows(InsufficientBalanceException.class, () -> transactionService.transfer(request));
    }

    @Test
    void testTransfer_sameAccount_throwsException() {
        TransferRequest request = new TransferRequest();
        request.setFromAccountNumber("1000000001");
        request.setToAccountNumber("1000000001");
        request.setAmount(new BigDecimal("100.00"));
        request.setIdempotencyKey("test-key-003");

        assertThrows(IllegalArgumentException.class, () -> transactionService.transfer(request));
    }

    @Test
    void testTransfer_duplicateIdempotencyKey_completedTransaction_returnsExisting() {
        Transaction existingTx = Transaction.builder()
                .id(UUID.randomUUID())
                .amount(new BigDecimal("1000.00"))
                .status(Transaction.TransactionStatus.COMPLETED)
                .idempotencyKey("duplicate-key")
                .referenceNumber("REF123")
                .build();

        when(transactionRepository.findByIdempotencyKey("duplicate-key")).thenReturn(Optional.of(existingTx));

        TransferRequest request = new TransferRequest();
        request.setFromAccountNumber("1000000001");
        request.setToAccountNumber("1000000002");
        request.setAmount(new BigDecimal("1000.00"));
        request.setIdempotencyKey("duplicate-key");

        Transaction result = transactionService.transfer(request);

        assertSame(existingTx, result);
        verify(accountRepository, never()).findByAccountNumberForUpdate(anyString());
        verify(transactionRepository, never()).save(any(Transaction.class));
    }

    @Test
    void testTransfer_duplicateIdempotencyKey_failedTransaction_deletesAndRetries() {
        Transaction failedTx = Transaction.builder()
                .id(UUID.randomUUID())
                .amount(new BigDecimal("1000.00"))
                .status(Transaction.TransactionStatus.FAILED)
                .idempotencyKey("failed-key")
                .referenceNumber("REF456")
                .build();

        Account from = createAccount("1000000001", new BigDecimal("5000.00"));
        Account to = createAccount("1000000002", new BigDecimal("1000.00"));

        when(transactionRepository.findByIdempotencyKey("failed-key")).thenReturn(Optional.of(failedTx));
        when(accountRepository.findByAccountNumberForUpdate("1000000001")).thenReturn(Optional.of(from));
        when(accountRepository.findByAccountNumberForUpdate("1000000002")).thenReturn(Optional.of(to));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> {
            Transaction tx = inv.getArgument(0);
            tx.setId(UUID.randomUUID());
            return tx;
        });
        when(kafkaTemplate.send(anyString(), anyString(), any())).thenReturn(CompletableFuture.completedFuture(null));

        TransferRequest request = new TransferRequest();
        request.setFromAccountNumber("1000000001");
        request.setToAccountNumber("1000000002");
        request.setAmount(new BigDecimal("2000.00"));
        request.setDescription("Retry after failure");
        request.setIdempotencyKey("failed-key");

        Transaction result = transactionService.transfer(request);

        assertNotNull(result);
        assertEquals(Transaction.TransactionStatus.COMPLETED, result.getStatus());
        assertEquals("failed-key", result.getIdempotencyKey());
        verify(transactionRepository).delete(failedTx);
        verify(transactionRepository).flush();
    }

    // --- Reversal balance check tests ---

    @Test
    void testReverseTransaction_sufficientBalance_succeeds() {
        Account from = createAccount("1000000001", new BigDecimal("0.00"));
        Account to = createAccount("1000000002", new BigDecimal("5000.00"));

        Transaction original = Transaction.builder()
                .id(UUID.randomUUID())
                .fromAccount(from)
                .toAccount(to)
                .amount(new BigDecimal("2000.00"))
                .type(Transaction.TransactionType.TRANSFER)
                .status(Transaction.TransactionStatus.COMPLETED)
                .referenceNumber("REF001")
                .build();

        when(transactionRepository.findById(original.getId())).thenReturn(Optional.of(original));
        when(accountRepository.findByAccountNumberForUpdate("1000000001")).thenReturn(Optional.of(from));
        when(accountRepository.findByAccountNumberForUpdate("1000000002")).thenReturn(Optional.of(to));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> {
            Transaction tx = inv.getArgument(0);
            if (tx.getId() == null) tx.setId(UUID.randomUUID());
            return tx;
        });

        Transaction result = transactionService.reverseTransaction(original.getId());

        assertNotNull(result);
        assertEquals(new BigDecimal("2000.00"), from.getBalance());
        assertEquals(new BigDecimal("3000.00"), to.getBalance());
        assertEquals(Transaction.TransactionStatus.REVERSED, original.getStatus());
    }

    @Test
    void testReverseTransaction_insufficientBalance_throwsException() {
        Account from = createAccount("1000000001", new BigDecimal("0.00"));
        Account to = createAccount("1000000002", new BigDecimal("500.00"));

        Transaction original = Transaction.builder()
                .id(UUID.randomUUID())
                .fromAccount(from)
                .toAccount(to)
                .amount(new BigDecimal("2000.00"))
                .type(Transaction.TransactionType.TRANSFER)
                .status(Transaction.TransactionStatus.COMPLETED)
                .referenceNumber("REF002")
                .build();

        when(transactionRepository.findById(original.getId())).thenReturn(Optional.of(original));
        when(accountRepository.findByAccountNumberForUpdate("1000000001")).thenReturn(Optional.of(from));
        when(accountRepository.findByAccountNumberForUpdate("1000000002")).thenReturn(Optional.of(to));

        assertThrows(InsufficientBalanceException.class,
                () -> transactionService.reverseTransaction(original.getId()));

        // Balances should remain unchanged
        assertEquals(new BigDecimal("0.00"), from.getBalance());
        assertEquals(new BigDecimal("500.00"), to.getBalance());
    }

    @Test
    void testReverseTransaction_insufficientBalance_logsAudit() {
        Account from = createAccount("1000000001", new BigDecimal("0.00"));
        Account to = createAccount("1000000002", new BigDecimal("100.00"));

        Transaction original = Transaction.builder()
                .id(UUID.randomUUID())
                .fromAccount(from)
                .toAccount(to)
                .amount(new BigDecimal("2000.00"))
                .type(Transaction.TransactionType.TRANSFER)
                .status(Transaction.TransactionStatus.COMPLETED)
                .referenceNumber("REF003")
                .build();

        when(transactionRepository.findById(original.getId())).thenReturn(Optional.of(original));
        when(accountRepository.findByAccountNumberForUpdate("1000000001")).thenReturn(Optional.of(from));
        when(accountRepository.findByAccountNumberForUpdate("1000000002")).thenReturn(Optional.of(to));

        assertThrows(InsufficientBalanceException.class,
                () -> transactionService.reverseTransaction(original.getId()));

        verify(auditLogger).log(eq("ADMIN"), eq("REVERSAL_FAILED"),
                contains("insufficient balance in destination account"));
    }

    @Test
    void testReverseTransaction_exactBalance_succeeds() {
        Account from = createAccount("1000000001", new BigDecimal("0.00"));
        Account to = createAccount("1000000002", new BigDecimal("2000.00"));

        Transaction original = Transaction.builder()
                .id(UUID.randomUUID())
                .fromAccount(from)
                .toAccount(to)
                .amount(new BigDecimal("2000.00"))
                .type(Transaction.TransactionType.TRANSFER)
                .status(Transaction.TransactionStatus.COMPLETED)
                .referenceNumber("REF004")
                .build();

        when(transactionRepository.findById(original.getId())).thenReturn(Optional.of(original));
        when(accountRepository.findByAccountNumberForUpdate("1000000001")).thenReturn(Optional.of(from));
        when(accountRepository.findByAccountNumberForUpdate("1000000002")).thenReturn(Optional.of(to));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> {
            Transaction tx = inv.getArgument(0);
            if (tx.getId() == null) tx.setId(UUID.randomUUID());
            return tx;
        });

        Transaction result = transactionService.reverseTransaction(original.getId());

        assertNotNull(result);
        assertEquals(new BigDecimal("2000.00"), from.getBalance());
        assertEquals(new BigDecimal("0.00"), to.getBalance());
    }
}
