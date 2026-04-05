package com.bank.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor
public class OtpRequest {
    @NotBlank(message = "Phone number is required")
    private String phoneNumber;
}
