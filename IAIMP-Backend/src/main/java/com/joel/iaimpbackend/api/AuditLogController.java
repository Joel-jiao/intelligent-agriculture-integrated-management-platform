package com.joel.iaimpbackend.api;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.common.result.PageResult;
import com.joel.iaimpbackend.entity.AuditLog;
import com.joel.iaimpbackend.entity.User;
import com.joel.iaimpbackend.mapper.AuditLogMapper;
import com.joel.iaimpbackend.mapper.UserMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/system/audit-logs")
@Tag(name = "审计日志（只读）")
public class AuditLogController {

    /** 与 auditLogs.logType 的 CHECK 约束保持一致 */
    private static final String LOGIN = "login";
    private static final String OPERATION = "operation";

    private final AuditLogMapper mapper;
    private final UserMapper userMapper;

    public AuditLogController(AuditLogMapper mapper, UserMapper userMapper) {
        this.mapper = mapper;
        this.userMapper = userMapper;
    }

    @GetMapping
    @Operation(summary = "分页列表", description = "logType 可选：login / operation；不传返回全量")
    public ApiResult<PageResult<AuditLog>> page(@RequestParam(defaultValue = "1") long page,
                                                @RequestParam(defaultValue = "10") long size,
                                                @RequestParam(required = false) String logType) {
        QueryWrapper<AuditLog> query = new QueryWrapper<AuditLog>().orderByDesc("time");
        if (logType != null && !logType.isBlank()) {
            if (!LOGIN.equals(logType) && !OPERATION.equals(logType)) {
                throw ApiException.badRequest("logType 只支持 login / operation");
            }
            query.eq("logType", logType);
        }
        IPage<AuditLog> p = mapper.selectPage(
                new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100)), query);
        fillAccounts(p.getRecords());
        return ApiResult.ok(PageResult.of(p));
    }

    @GetMapping("/{id}")
    @Operation(summary = "查询详情")
    public ApiResult<AuditLog> get(@PathVariable Long id) {
        AuditLog entity = mapper.selectById(id);
        if (entity == null) {
            throw ApiException.notFound("记录不存在");
        }
        fillAccounts(List.of(entity));
        return ApiResult.ok(entity);
    }

    /** 只读回填 account：一次批量查 users，历史空 accountId 保持 null。 */
    private void fillAccounts(List<AuditLog> rows) {
        Set<Long> ids = rows.stream()
                .map(AuditLog::getAccountId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return;
        }
        Map<Long, String> accounts = userMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(User::getId, User::getAccount));
        rows.forEach(row -> row.setAccount(accounts.get(row.getAccountId())));
    }
}
