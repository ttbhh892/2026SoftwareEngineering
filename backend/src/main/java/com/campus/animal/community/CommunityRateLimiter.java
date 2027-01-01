package com.campus.animal.community;

import com.campus.animal.support.web.BusinessException;
import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** Shared across application instances. Redis failure refuses NEW writes rather than bypassing quota. */
@Service
public class CommunityRateLimiter {
    private static final DefaultRedisScript<Long> SCRIPT = new DefaultRedisScript<>("""
        local current = tonumber(redis.call('GET', KEYS[1]) or '0')
        if current >= tonumber(ARGV[1]) then return 0 end
        redis.call('INCR', KEYS[1])
        redis.call('EXPIRE', KEYS[1], 120)
        return 1
        """, Long.class);
    private final StringRedisTemplate redis;
    private final int limit;
    public CommunityRateLimiter(StringRedisTemplate redis, @Value("${community.publish-per-minute:5}") int limit) {
        if (limit < 1) throw new IllegalArgumentException("publish-per-minute must be positive");
        this.redis = redis; this.limit = limit;
    }
    public int limit() { return limit; }
    public void check(long userId) {
        Long allowed;
        try { allowed = redis.execute(SCRIPT, List.of("community:publish:"+userId+":"+Instant.now().getEpochSecond()/60), Integer.toString(limit)); }
        catch (org.springframework.dao.DataAccessException e) {
            throw new BusinessException("COMMUNITY_RATE_LIMIT_UNAVAILABLE", "发布服务暂不可用，请稍后重试", HttpStatus.SERVICE_UNAVAILABLE);
        }
        if (allowed == null) throw new BusinessException("COMMUNITY_RATE_LIMIT_UNAVAILABLE", "发布服务暂不可用，请稍后重试", HttpStatus.SERVICE_UNAVAILABLE);
        if (allowed == 0) throw new BusinessException("RATE_LIMITED", "发布过于频繁，请稍后再试", HttpStatus.TOO_MANY_REQUESTS);
    }
}
