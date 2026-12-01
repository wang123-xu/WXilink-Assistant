package dev.wxassistant.auth;

import dev.wxassistant.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.Map;

@RestController
class AccountController {

    private final AccountService accounts;
    private final AuthenticationManager authentication;
    private final SecurityContextRepository contexts;
    private final CsrfTokenRepository csrfTokens;
    private final ChangeSessionIdAuthenticationStrategy sessions = new ChangeSessionIdAuthenticationStrategy();

    AccountController(AccountService accounts, AuthenticationManager authentication, SecurityContextRepository contexts,
                      CsrfTokenRepository csrfTokens) {
        this.accounts = accounts;
        this.authentication = authentication;
        this.contexts = contexts;
        this.csrfTokens = csrfTokens;
    }

    record Login(String username, String password) {}
    record Registration(String username, String password, String inviteCode) {}

    @GetMapping("/api/auth/csrf")
    Map<String, String> csrf(CsrfToken csrfToken, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return Map.of("headerName", csrfToken.getHeaderName(), "token", csrfToken.getToken());
    }

    @GetMapping("/api/auth/me")
    AccountService.Account me(Principal viewer, HttpServletRequest request) {
        var account = accounts.account(viewer.getName());
        if (!BrowserSessions.operator(request) && "USER".equals(account.role())) {
            accounts.recordPublicAccess(account.id());
        }
        return account;
    }

    @PostMapping("/api/auth/guest")
    AccountService.Account guest(Principal viewer, HttpServletRequest request, HttpServletResponse response) {
        if (viewer != null) {
            var current = accounts.account(viewer.getName());
            if ("USER".equals(current.role())) {
                accounts.recordPublicAccess(current.id());
                return current;
            }
        }
        var account = accounts.guest();
        var guest = UsernamePasswordAuthenticationToken.authenticated(
                account.username(), null, AuthorityUtils.createAuthorityList("ROLE_USER"));
        saveSession(guest, request, response);
        request.getSession().setMaxInactiveInterval((int) BrowserSessions.GUEST_LIFETIME.toSeconds());
        accounts.recordPublicAccess(account.id());
        return account;
    }

    @PostMapping("/api/auth/login")
    AccountService.Account login(@RequestBody Login login, HttpServletRequest request, HttpServletResponse response) {
        String name = AccountService.normalize(login.username());
        String password = login.password();
        if (!name.matches("[a-z0-9][a-z0-9_.-]{2,31}") || password == null
            || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ApiException(401, "用户名或密码错误。");
        }
        try {
            var result = authentication.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(name, password));
            if (result.getAuthorities().stream().noneMatch(role -> role.getAuthority().equals("ROLE_ADMIN"))) {
                throw new ApiException(403, "请使用管理员账号登录。");
            }
            saveSession(result, request, response);
            return accounts.account(name);
        } catch (AuthenticationException error) {
            throw new ApiException(401, "用户名或密码错误。");
        }
    }

    private void saveSession(Authentication auth, HttpServletRequest request, HttpServletResponse response) {
        sessions.onAuthentication(auth, request, response);
        csrfTokens.saveToken(null, request, response);
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
    }

    @PostMapping("/api/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    AccountService.Account register(@RequestBody Registration registration) {
        return accounts.register(registration.username(), registration.password(), registration.inviteCode());
    }

    @PostMapping("/api/admin/invites")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, String> invite(Principal viewer) {
        return Map.of("code", accounts.invite(viewer.getName()));
    }
}
