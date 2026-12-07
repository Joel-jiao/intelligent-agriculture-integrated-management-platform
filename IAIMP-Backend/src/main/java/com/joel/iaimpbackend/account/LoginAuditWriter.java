package com.joel.iaimpbackend.account;

import com.joel.iaimpbackend.entity.AuditLog;
import com.joel.iaimpbackend.mapper.AuditLogMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 登录审计写入器：独立事务提交。
 *
 * <p>登录失败时 {@code AuthService.login} 会抛 {@code ApiException} 让外层事务回滚，
 * 若审计行写在同一事务里会被一并撤销（失败尝试将完全不可见）。这里用
 * {@link Propagation#REQUIRES_NEW} 让审计行独立提交，同时不改变业务事务的回滚语义。
 *
 * <p>写入前按列宽截断 {@code name} / {@code ip}：账号不存在时 {@code name} 来自请求体、
 * {@code ip} 来自请求头，都不受控，超长会让整条审计记录静默丢失（调用方吞异常）。
 */
@Service
public class LoginAuditWriter {

    /** auditLogs.name VARCHAR(64) NOT NULL */
    private static final int MAX_NAME = 64;
    /** auditLogs.ip VARCHAR(64) NOT NULL */
    private static final int MAX_IP = 64;

    private final AuditLogMapper auditLogMapper;

    public LoginAuditWriter(AuditLogMapper auditLogMapper) {
        this.auditLogMapper = auditLogMapper;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void write(AuditLog entry) {
        entry.setName(truncate(entry.getName(), MAX_NAME));
        entry.setIp(truncate(entry.getIp(), MAX_IP));
        auditLogMapper.insert(entry);
    }

    private static String truncate(String value, int max) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
