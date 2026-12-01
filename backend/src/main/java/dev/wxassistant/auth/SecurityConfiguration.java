package dev.wxassistant.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorityAuthorizationManager;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.context.DelegatingSecurityContextRepository;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;

import java.io.IOException;
import java.util.Map;

@Configuration
class SecurityConfiguration {

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    AuthenticationManager authenticationManager(UserDetailsService users, PasswordEncoder encoder) {
        var provider = new DaoAuthenticationProvider(users);
        provider.setPasswordEncoder(encoder);
        return new ProviderManager(provider);
    }

    @Bean
    SecurityContextRepository contexts() {
        return new DelegatingSecurityContextRepository(
            new RequestAttributeSecurityContextRepository(), new HttpSessionSecurityContextRepository());
    }

    @Bean
    CsrfTokenRepository csrfTokens() {
        return new HttpSessionCsrfTokenRepository();
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http, SecurityContextRepository contexts,
                                 CsrfTokenRepository csrfTokens, ObjectMapper json, StringRedisTemplate redis)
        throws Exception {
        var admin = AuthorityAuthorizationManager.<RequestAuthorizationContext>hasRole("ADMIN");
        return http
            .securityContext(context -> context.securityContextRepository(contexts))
            .requestCache(cache -> cache.disable())
            .csrf(csrf -> csrf.csrfTokenRepository(csrfTokens))
            .authorizeHttpRequests(routes -> routes
                .requestMatchers("/api/auth/csrf", "/actuator/health", "/error").permitAll()
                .requestMatchers("/api/auth/login", "/api/auth/register")
                    .access((auth, context) -> new AuthorizationDecision(BrowserSessions.operator(context.getRequest())))
                .requestMatchers("/api/auth/guest")
                    .access((auth, context) -> new AuthorizationDecision(!BrowserSessions.operator(context.getRequest())))
                .requestMatchers("/api/admin/**")
                    .access((auth, context) -> BrowserSessions.operator(context.getRequest())
                            ? new AuthorizationDecision(admin.authorize(auth, context).isGranted()) : new AuthorizationDecision(false))
                .requestMatchers("/api/conversations/**", "/api/wechat/**", "/api/reminders/**").hasRole("USER")
                .requestMatchers(HttpMethod.GET, "/api/cities", "/api/cities/{citySlug}").hasRole("USER")
                .anyRequest().authenticated())
            .exceptionHandling(errors -> errors
                .authenticationEntryPoint((request, response, error) ->
                    writeError(json, response, 401, "请先登录。"))
                .accessDeniedHandler((request, response, error) ->
                    writeError(json, response, 403, "没有权限或请求令牌已过期，请刷新后重试。")))
            .logout(logout -> logout
                .logoutUrl("/api/auth/logout")
                .logoutSuccessHandler((request, response, auth) -> response.setStatus(204)))
            .addFilterBefore(new RequestRateLimit(redis, json), AuthorizationFilter.class)
            .build();
    }

    static void writeError(ObjectMapper json, HttpServletResponse response, int status, String message)
        throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        json.writeValue(response.getOutputStream(), Map.of("message", message));
    }
}
