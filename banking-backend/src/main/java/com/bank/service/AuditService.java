package com.bank.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Map;

@Service
@Slf4j
public class AuditService {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    public AuditService(@Autowired(required = false) KafkaTemplate<String, Object> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    @Async
    public void logAction(String userId, String action, String detail) {
        Map<String, Object> event = Map.of(
                "userId", userId,
                "action", action,
                "detail", detail,
                "timestamp", LocalDateTime.now().toString()
        );

        if (kafkaTemplate == null) {
            log.info("[AUDIT] {} - {} - {}", userId, action, detail);
            return;
        }

        kafkaTemplate.send("audit-log", userId, event)
                .whenComplete((result, ex) -> {
                    if (ex != null) {
                        log.error("Failed to send audit log to Kafka: {}", ex.getMessage());
                    } else {
                        log.debug("Audit log sent: {} - {}", action, detail);
                    }
                });
    }
}
