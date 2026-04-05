package com.bank.repository;

import com.bank.model.Transaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface TransactionRepository extends JpaRepository<Transaction, UUID> {

    @Query("SELECT t FROM Transaction t WHERE t.fromAccount.accountNumber = :acctNum OR t.toAccount.accountNumber = :acctNum ORDER BY t.createdAt DESC")
    Page<Transaction> findByAccountNumber(@Param("acctNum") String accountNumber, Pageable pageable);

    Optional<Transaction> findByIdempotencyKey(String idempotencyKey);
}
