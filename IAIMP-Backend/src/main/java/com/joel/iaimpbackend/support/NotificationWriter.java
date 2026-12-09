package com.joel.iaimpbackend.support;

import com.joel.iaimpbackend.common.security.CurrentUser;
import com.joel.iaimpbackend.entity.Message;
import com.joel.iaimpbackend.mapper.MessageMapper;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 站内消息统一写入器。
 *
 * <p>{@code toAccount} 为 {@code null} 表示全局消息（B4 告警消息语义）；非空表示仅该账号可见
 * （{@code users.account} 全局唯一）。{@code category} 取 告警 / 工单 / 召回 / 安全 / 系统。
 *
 * <p>{@code from_account} 为 NOT NULL：有登录上下文取当前账号，定时任务 / 系统触发回落 {@code system}。
 */
@Component
public class NotificationWriter {

    /** messages.title VARCHAR(128) */
    private static final int MAX_TITLE = 128;

    private final MessageMapper messageMapper;
    private final NaturalKeyGenerator generator;

    public NotificationWriter(MessageMapper messageMapper, NaturalKeyGenerator generator) {
        this.messageMapper = messageMapper;
        this.generator = generator;
    }

    public Message send(String toAccount, String category, String level, String title, String body) {
        Message message = new Message();
        message.setNo(generator.next("messages.no", "messages", "no", "MSG-", 2, false));
        message.setTitle(truncate(title, MAX_TITLE));
        message.setBody(body);
        message.setTime(LocalDateTime.now());
        message.setLevel(level);
        message.setRead(false);
        message.setToAccount(toAccount);
        message.setCategory(category);
        CurrentUser.User user = CurrentUser.get();
        message.setFromAccount(user == null || user.account() == null ? "system" : user.account());
        messageMapper.insert(message);
        return message;
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
