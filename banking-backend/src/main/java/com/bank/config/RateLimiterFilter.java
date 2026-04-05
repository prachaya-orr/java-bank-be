package com.bank.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Component
public class RateLimiterFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RateLimiterFilter.class);

    private static final String LOGIN_PATH = "/api/auth/login";
    private static final String TRANSFER_PATH = "/api/transaction/transfer";
    private static final int LOGIN_LIMIT = 5;
    private static final int TRANSFER_LIMIT = 10;
    private static final long WINDOW_SECONDS = 60;

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public RateLimiterFilter(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = new ObjectMapper();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        String uri = request.getRequestURI();
        String endpoint;
        int limit;

        if (LOGIN_PATH.equals(uri)) {
            endpoint = "login";
            limit = LOGIN_LIMIT;
        } else if (TRANSFER_PATH.equals(uri)) {
            endpoint = "transfer";
            limit = TRANSFER_LIMIT;
        } else {
            filterChain.doFilter(request, response);
            return;
        }

        String clientIp = request.getRemoteAddr();
        String redisKey = "rate:" + endpoint + ":" + clientIp;

        try {
            Long count = redisTemplate.opsForValue().increment(redisKey);
            if (count != null && count == 1) {
                redisTemplate.expire(redisKey, WINDOW_SECONDS, TimeUnit.SECONDS);
            }

            if (count != null && count > limit) {
                Long ttl = redisTemplate.getExpire(redisKey, TimeUnit.SECONDS);
                long retryAfter = (ttl != null && ttl > 0) ? ttl : WINDOW_SECONDS;

                response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.setHeader("Retry-After", String.valueOf(retryAfter));

                Map<String, Object> body = new LinkedHashMap<>();
                body.put("error", "Rate limit exceeded");
                body.put("retryAfter", retryAfter);

                objectMapper.writeValue(response.getOutputStream(), body);
                return;
            }
        } catch (Exception ex) {
            log.warn("Redis error during rate limiting for key '{}': {}", redisKey, ex.getMessage());
            // fail-open: allow request through when Redis is unavailable
        }

        filterChain.doFilter(request, response);
    }
}
