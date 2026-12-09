package com.joel.iaimpbackend.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.joel.iaimpbackend.entity.AuditLog;
import com.joel.iaimpbackend.mapper.AuditLogMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 异地登录提醒：与上一次成功登录的 IP 不同时，给本人写一条定向站内消息。
 *
 * <p>独立事务（{@link Propagation#REQUIRES_NEW}）：提醒写库失败不能影响登录，也不能把登录事务拖入回滚。
 * 只比 IP，无设备指纹 / 地理库；XFF 可伪造、NAT 与开发代理会误报，只作提醒，不构成安全控制。
 */
@Service
public class LoginAlertWriter {

    private static final DateTimeFormatter MINUTE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final int MAX_ACCOUNT = 64;

    private final AuditLogMapper auditLogMapper;
    private final NotificationWriter notificationWriter;

    @Value("${app.auth.login-alert.enabled:true}")
    private boolean enabled;

    public LoginAlertWriter(AuditLogMapper auditLogMapper, NotificationWriter notificationWriter) {
        this.auditLogMapper = auditLogMapper;
        this.notificationWriter = notificationWriter;
    }

    /**
     * 必须在写本次登录审计<b>之前</b>调用，否则「最近一次成功登录」会命中本次登录。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void remind(Long accountId, String account, String ip) {
        if (!enabled || accountId == null || account == null || ip == null || ip.isBlank()) {
            return;
        }
        List<AuditLog> rows = auditLogMapper.selectList(new LambdaQueryWrapper<AuditLog>()
                .eq(AuditLog::getAccountId, accountId)
                .eq(AuditLog::getLogType, "login")
                .eq(AuditLog::getAction, "登录系统")
                .eq(AuditLog::getResult, "成功")
                .orderByDesc(AuditLog::getTime)
                .orderByDesc(AuditLog::getId)
                .last("LIMIT 1"));
        if (rows.isEmpty()) {
            return;
        }
        String previousIp = rows.get(0).getIp();
        if (previousIp == null || previousIp.isBlank() || previousIp.equals(ip)) {
            return;
        }
        String body = "账号 " + truncate(account, MAX_ACCOUNT)
                + " 于 " + LocalDateTime.now().format(MINUTE)
                + " 从新的 IP " + truncate(ip, MAX_ACCOUNT) + " 登录（上次 "
                + truncate(previousIp, MAX_ACCOUNT) + "）。若非本人操作，请立即修改密码。";
        notificationWriter.send(account, "安全", "重要", "异地登录提醒", body);
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
