package dev.wxassistant.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

class RequestRateLimit extends OncePerRequestFilter {

    private static final RedisScript<Long> INCREMENT = RedisScript.of("""
        local count = redis.call('INCR', KEYS[1])
        if count == 1 then redis.call('EXPIRE', KEYS[1], 60) end
        return count
        """, Long.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper json;

    RequestRateLimit(StringRedisTemplate redis, ObjectMapper json) {
        this.redis = redis;
        this.json = json;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws IOException, ServletException {
        String route = request.getServletPath();
        String bucket = null;
        int limit = 30;
        if ("POST".equals(request.getMethod())) {
            if ("/api/auth/guest".equals(route)) {
                bucket = "guest:" + request.getRemoteAddr();
                limit = 15;
            } else if ("/api/auth/login".equals(route) || "/api/auth/register".equals(route)) {
                bucket = "auth:" + request.getRemoteAddr();
            } else if (route.startsWith("/api/conversations/") && route.endsWith("/turns")) {
                var auth = SecurityContextHolder.getContext().getAuthentication();
                if (auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken)) {
                    bucket = "turns:" + auth.getName();
                    limit = 20;
                }
            }
        }

        if (bucket != null) {
            try {
                Long count = redis.execute(INCREMENT, List.of("wxassistant:limit:" + bucket));
                if (count != null && count > limit) {
                    response.setHeader("Retry-After", "60");
                    SecurityConfiguration.writeError(json, response, 429, "操作过于频繁，请稍后再试。");
                    return;
                }
            } catch (DataAccessException error) {
                SecurityConfiguration.writeError(json, response, 503, "服务暂时不可用，请稍后重试。");
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
