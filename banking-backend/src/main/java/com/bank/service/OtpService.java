package com.bank.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;

@Service
@RequiredArgsConstructor
public class OtpService {

    private final StringRedisTemplate redisTemplate;
    private final SecureRandom random = new SecureRandom();

    public String generateOtp() {
        return String.format("%06d", random.nextInt(1_000_000));
    }

    public void saveOtp(String phone, String otp) {
        redisTemplate.opsForValue().set("otp:" + phone, otp, Duration.ofSeconds(300));
    }

    public boolean validateOtp(String phone, String otp) {
        String key = "otp:" + phone;
        String stored = redisTemplate.opsForValue().get(key);
        if (stored != null && stored.equals(otp)) {
            redisTemplate.delete(key);
            return true;
        }
        return false;
    }
}
