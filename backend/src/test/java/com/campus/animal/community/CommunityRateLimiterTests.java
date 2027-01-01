package com.campus.animal.community;

import com.campus.animal.support.web.BusinessException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class CommunityRateLimiterTests {
    @Test void unavailableRedisAndNullResultRefuseNewPublication() {
        var redis=mock(StringRedisTemplate.class);
        when(redis.execute(any(RedisScript.class),anyList(),any(Object[].class))).thenThrow(new RedisConnectionFailureException("offline"));
        var limiter=new CommunityRateLimiter(redis,5);
        assertThatThrownBy(()->limiter.check(1)).isInstanceOf(BusinessException.class).hasMessageContaining("暂不可用");
        reset(redis);
        assertThatThrownBy(()->limiter.check(1)).isInstanceOf(BusinessException.class).hasMessageContaining("暂不可用");
    }
    @Test void exhaustedSharedCounterRefusesPublication() {
        var redis=mock(StringRedisTemplate.class);
        when(redis.execute(any(RedisScript.class),anyList(),any(Object[].class))).thenReturn(0L);
        assertThatThrownBy(()->new CommunityRateLimiter(redis,5).check(1)).isInstanceOf(BusinessException.class).hasMessageContaining("频繁");
        assertThatThrownBy(()->new CommunityRateLimiter(redis,0)).isInstanceOf(IllegalArgumentException.class);
    }
}
