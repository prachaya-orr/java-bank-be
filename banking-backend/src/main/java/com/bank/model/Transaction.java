package com.bank.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "transactions")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Transaction {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "from_account_id")
    private Account fromAccount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "to_account_id")
    private Account toAccount;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TransactionType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private TransactionStatus status = TransactionStatus.PENDING;

    private String description;

    @Column(unique = true, nullable = false)
    private String referenceNumber;

    @Column(unique = true)
    private String idempotencyKey;

    @Column(updatable = false)
    private LocalDateTime createdAt;

    public enum TransactionType { TRANSFER, DEPOSIT, WITHDRAWAL }
    public enum TransactionStatus { PENDING, COMPLETED, FAILED, REVERSED }

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }
}
