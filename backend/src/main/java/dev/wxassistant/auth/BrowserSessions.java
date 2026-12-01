package dev.wxassistant.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.session.web.http.CookieHttpSessionIdResolver;
import org.springframework.session.web.http.DefaultCookieSerializer;
import org.springframework.session.web.http.HttpSessionIdResolver;

import java.time.Duration;
import java.util.List;

@Configuration
class BrowserSessions {

    static final Duration GUEST_LIFETIME = Duration.ofDays(14);

    static boolean operator(HttpServletRequest request) {
        return "1".equals(request.getHeader("X-WX-Operator"));
    }

    @Bean
    HttpSessionIdResolver browserSessionResolver(@Value("${server.servlet.session.cookie.secure:false}") boolean secure) {
        var web = cookie("WXASSISTANT_WEB", "/", (int) GUEST_LIFETIME.toSeconds(), secure);
        var admin = cookie("WXASSISTANT_ADMIN", "/admin", -1, secure);
        return new HttpSessionIdResolver() {
            private HttpSessionIdResolver forRequest(HttpServletRequest request) {
                return operator(request) ? admin : web;
            }

            @Override
            public List<String> resolveSessionIds(HttpServletRequest request) {
                return forRequest(request).resolveSessionIds(request);
            }

            @Override
            public void setSessionId(HttpServletRequest request, HttpServletResponse response, String sessionId) {
                forRequest(request).setSessionId(request, response, sessionId);
            }

            @Override
            public void expireSession(HttpServletRequest request, HttpServletResponse response) {
                forRequest(request).expireSession(request, response);
            }
        };
    }

    private HttpSessionIdResolver cookie(String name, String path, int age, boolean secure) {
        var serializer = new DefaultCookieSerializer();
        serializer.setCookieName(name);
        serializer.setCookiePath(path);
        serializer.setCookieMaxAge(age);
        serializer.setUseHttpOnlyCookie(true);
        serializer.setUseSecureCookie(secure);
        serializer.setSameSite("Lax");
        var resolver = new CookieHttpSessionIdResolver();
        resolver.setCookieSerializer(serializer);
        return resolver;
    }
}
