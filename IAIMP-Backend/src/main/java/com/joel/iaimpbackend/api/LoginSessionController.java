package com.joel.iaimpbackend.api;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.common.result.PageResult;
import com.joel.iaimpbackend.entity.LoginSession;
import com.joel.iaimpbackend.mapper.LoginSessionMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/system/login-sessions")
@Tag(name = "登录会话（只读）")
public class LoginSessionController {

    private final LoginSessionMapper mapper;

    public LoginSessionController(LoginSessionMapper mapper) {
        this.mapper = mapper;
    }

    @GetMapping
    @Operation(summary = "分页列表")
    public ApiResult<PageResult<LoginSession>> page(@RequestParam(defaultValue = "1") long page,
                                                    @RequestParam(defaultValue = "10") long size) {
        IPage<LoginSession> p = mapper.selectPage(
                new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100)),
                new QueryWrapper<LoginSession>().orderByDesc("time"));
        return ApiResult.ok(PageResult.of(p));
    }
}
