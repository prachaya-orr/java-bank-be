package com.bank.dto;

import jakarta.validation.constraints.NotNull;
import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor
public class CreateAccountRequest {
    @NotNull(message = "Account type is required")
    private String accountType;
}
