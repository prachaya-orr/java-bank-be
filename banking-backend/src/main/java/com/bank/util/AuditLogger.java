package com.bank.util;

import com.bank.service.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AuditLogger {

    private final AuditService auditService;

    public void log(String userId, String action, String detail) {
        auditService.logAction(userId, action, detail);
    }
}
