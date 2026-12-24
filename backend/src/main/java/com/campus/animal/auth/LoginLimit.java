package com.campus.animal.auth;

import com.campus.animal.support.web.BusinessException;
import java.util.HashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
class LoginLimit {
    private final Map<String, Integer> counts = new HashMap<>();
    private long window;

    synchronized void check(String ip) {
        long minute = System.currentTimeMillis() / 60000;
        if (minute != window) {
            counts.clear();
            window = minute;
        }
        if ((!counts.containsKey(ip) && counts.size() >= 10000) || counts.merge(ip, 1, Integer::sum) > 20) {
            throw new BusinessException("RATE_LIMITED", "登录过于频繁，请稍后重试", HttpStatus.TOO_MANY_REQUESTS);
        }
    }
}
