package com.bank.service;

import com.bank.exception.AccountFrozenException;
import com.bank.exception.AccountNotFoundException;
import com.bank.model.Account;
import com.bank.model.Account.AccountStatus;
import com.bank.model.Account.AccountType;
import com.bank.model.User;
import com.bank.repository.AccountRepository;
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
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private AuditLogger auditLogger;

    @Mock
    private KafkaTemplate<String, Object> kafkaTemplate;

    @InjectMocks
    private AccountService accountService;

    @Test
    void testDeposit_success() {
        User user = User.builder().id(UUID.randomUUID()).username("testuser").build();
        Account account = Account.builder()
                .id(UUID.randomUUID())
                .accountNumber("1234567890")
                .balance(new BigDecimal("1000.00"))
                .status(AccountStatus.ACTIVE)
                .user(user)
                .build();

        when(accountRepository.findByAccountNumberForUpdate("1234567890")).thenReturn(Optional.of(account));
        when(accountRepository.save(any(Account.class))).thenReturn(account);
        when(kafkaTemplate.send(anyString(), anyString(), any())).thenReturn(CompletableFuture.completedFuture(null));

        Account result = accountService.deposit("1234567890", new BigDecimal("500.00"));

        assertEquals(new BigDecimal("1500.00"), result.getBalance());
        verify(accountRepository).save(account);
    }

    @Test
    void testDeposit_frozenAccount_throwsException() {
        Account account = Account.builder()
                .id(UUID.randomUUID())
                .accountNumber("1234567890")
                .balance(new BigDecimal("1000.00"))
                .status(AccountStatus.FROZEN)
                .build();

        when(accountRepository.findByAccountNumberForUpdate("1234567890")).thenReturn(Optional.of(account));

        assertThrows(AccountFrozenException.class,
                () -> accountService.deposit("1234567890", new BigDecimal("500.00")));
    }

    @Test
    void testGetAccount_notFound_throwsException() {
        when(accountRepository.findByAccountNumber("9999999999")).thenReturn(Optional.empty());

        assertThrows(AccountNotFoundException.class,
                () -> accountService.getAccountByNumber("9999999999"));
    }
}
