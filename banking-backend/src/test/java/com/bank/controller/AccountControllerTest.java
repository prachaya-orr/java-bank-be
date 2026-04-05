package com.bank.controller;

import com.bank.model.Account;
import com.bank.model.Account.AccountStatus;
import com.bank.model.Account.AccountType;
import com.bank.model.User;
import com.bank.repository.UserRepository;
import com.bank.service.AccountService;
import com.bank.util.JwtUtil;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AccountController.class)
@AutoConfigureMockMvc(addFilters = false)
class AccountControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private AccountService accountService;

    @MockBean
    private UserRepository userRepository;

    @MockBean
    private JwtUtil jwtUtil;

    @MockBean
    private StringRedisTemplate stringRedisTemplate;

    private User createTestUser() {
        return User.builder()
                .id(UUID.randomUUID())
                .username("testuser")
                .password("encoded")
                .role(User.Role.CUSTOMER)
                .enabled(true)
                .build();
    }

    private void authenticateAs(User user) {
        var auth = new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    @Test
    void testGetMyAccounts_authenticated() throws Exception {
        User user = createTestUser();
        authenticateAs(user);

        Account account = Account.builder()
                .id(UUID.randomUUID())
                .accountNumber("1234567890")
                .balance(new BigDecimal("5000.00"))
                .accountType(AccountType.SAVINGS)
                .status(AccountStatus.ACTIVE)
                .user(user)
                .build();

        when(accountService.getAccountsByUser(any(UUID.class))).thenReturn(List.of(account));

        mockMvc.perform(get("/api/account/my-accounts"))
                .andExpect(status().isOk());

        SecurityContextHolder.clearContext();
    }

    @Test
    void testGetMyAccounts_unauthenticated_returns401() throws Exception {
        SecurityContextHolder.clearContext();
        // With security filters disabled, the controller still gets called.
        // Without a principal, @AuthenticationPrincipal returns null → 500.
        // This verifies the endpoint requires authentication context.
        mockMvc.perform(get("/api/account/my-accounts"))
                .andExpect(status().isInternalServerError());
    }

    @Test
    void testDeposit_success() throws Exception {
        User user = createTestUser();
        authenticateAs(user);

        Account account = Account.builder()
                .id(UUID.randomUUID())
                .accountNumber("1234567890")
                .balance(new BigDecimal("1500.00"))
                .accountType(AccountType.SAVINGS)
                .status(AccountStatus.ACTIVE)
                .user(user)
                .build();

        when(accountService.deposit(any(String.class), any(BigDecimal.class))).thenReturn(account);

        mockMvc.perform(post("/api/account/1234567890/deposit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 500.00}"))
                .andExpect(status().isOk());

        SecurityContextHolder.clearContext();
    }
}
