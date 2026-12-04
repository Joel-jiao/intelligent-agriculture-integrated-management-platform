package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.User;
import com.joel.iaimpbackend.mapper.UserMapper;
import com.joel.iaimpbackend.support.SessionTimeout;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/system/users")
@Tag(name = "用户与账号")
public class UserController extends BaseCrudController<User> {

    private final UserMapper mapper;
    private final PasswordEncoder passwordEncoder;

    public UserController(UserMapper mapper, PasswordEncoder passwordEncoder) {
        super(mapper);
        this.mapper = mapper;
        this.passwordEncoder = passwordEncoder;
    }

    @PostMapping
    @Operation(summary = "新增用户")
    public ApiResult<User> create(@RequestBody User user) {
        // 会话超时：null 走数据库默认 720；非 null 必须是 5~43200 的整数（签发侧对 <= 0 会静默回落 12 小时）
        user.setSessionTimeout(SessionTimeout.validateOrNull(user.getSessionTimeout(), "sessionTimeout"));
        if (user.getPassword() != null && !user.getPassword().isBlank()) {
            user.setPassword(passwordEncoder.encode(user.getPassword()));
        }
        mapper.insert(user);
        return ApiResult.ok(user);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新用户", description = "密码仅在显式传入时重置")
    public ApiResult<User> update(@PathVariable Long id, @RequestBody User user) {
        // 不传（null）表示不修改；传了则必须是 5~43200 的整数
        user.setSessionTimeout(SessionTimeout.validateOrNull(user.getSessionTimeout(), "sessionTimeout"));
        if (user.getPassword() != null && !user.getPassword().isBlank()) {
            user.setPassword(passwordEncoder.encode(user.getPassword()));
        } else {
            user.setPassword(null);
        }
        user.setId(id);
        assertUpdated(mapper.updateById(user), id);
        return ApiResult.ok(mapper.selectById(id));
    }
}
