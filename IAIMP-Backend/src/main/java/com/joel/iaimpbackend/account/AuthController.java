package com.joel.iaimpbackend.account;

import com.joel.iaimpbackend.account.dto.ChangePasswordRequest;
import com.joel.iaimpbackend.account.dto.LoginRequest;
import com.joel.iaimpbackend.account.dto.LoginResponse;
import com.joel.iaimpbackend.account.dto.RegisterRequest;
import com.joel.iaimpbackend.account.dto.RegisterResponse;
import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "认证", description = "登录与修改密码")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    @Operation(summary = "登录", description = "校验账号密码并签发令牌，portal 取 admin/ops/sup/app")
    public LoginResponse login(@RequestBody LoginRequest request, HttpServletRequest http) {
        if (request.portal() == null || request.portal().isBlank()
                || request.account() == null || request.account().isBlank()) {
            throw ApiException.badRequest("账号或密码错误");
        }
        return authService.login(request.portal(), request.account(), request.password(), clientIp(http));
    }

    @PostMapping("/register")
    @Operation(summary = "注册账号",
            description = "匿名只能注册农户；注册管理员/运维/监管等角色需携带拥有 users 权限的令牌（运维端）")
    public RegisterResponse register(@RequestBody RegisterRequest request) {
        if (request == null) {
            throw ApiException.badRequest("请求体不能为空");
        }
        return authService.register(request.account(), request.password(), request.name(),
                request.phone(), request.role());
    }

    @PostMapping("/change-password")
    @Operation(summary = "修改密码", description = "需携带登录令牌，校验原密码后更新")
    public Map<String, Boolean> changePassword(@RequestBody ChangePasswordRequest request) {
        authService.changePassword(CurrentUser.get(), request.oldPassword(), request.newPassword());
        return Map.of("ok", true);
    }

    @PostMapping("/logout")
    @Operation(summary = "登出", description = "作废当前令牌（其他会话不受影响）")
    public Map<String, Boolean> logout(HttpServletRequest request) {
        authService.logout(bearerToken(request), clientIp(request));
        return Map.of("ok", true);
    }

    private String bearerToken(HttpServletRequest request) {
        String auth = request.getHeader("Authorization");
        return (auth != null && auth.startsWith("Bearer ")) ? auth.substring(7) : "";
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        String remote = request.getRemoteAddr();
        return remote == null ? "" : remote;
    }
}
