package com.joel.iaimpbackend.api;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.common.result.PageResult;
import com.joel.iaimpbackend.entity.AuditLog;
import com.joel.iaimpbackend.mapper.AuditLogMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/system/audit-logs")
@Tag(name = "审计日志（只读）")
public class AuditLogController {

    private final AuditLogMapper mapper;

    public AuditLogController(AuditLogMapper mapper) {
        this.mapper = mapper;
    }

    @GetMapping
    @Operation(summary = "分页列表")
    public ApiResult<PageResult<AuditLog>> page(@RequestParam(defaultValue = "1") long page,
                                                @RequestParam(defaultValue = "10") long size) {
        IPage<AuditLog> p = mapper.selectPage(
                new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100)),
                new QueryWrapper<AuditLog>().orderByDesc("time"));
        return ApiResult.ok(PageResult.of(p));
    }

    @GetMapping("/{id}")
    @Operation(summary = "查询详情")
    public ApiResult<AuditLog> get(@PathVariable Long id) {
        AuditLog entity = mapper.selectById(id);
        if (entity == null) {
            throw ApiException.notFound("记录不存在");
        }
        return ApiResult.ok(entity);
    }
}
