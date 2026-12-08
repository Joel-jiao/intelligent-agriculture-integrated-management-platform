package com.joel.iaimpbackend.support;

import com.joel.iaimpbackend.common.security.CurrentUser;
import com.joel.iaimpbackend.entity.Alarm;
import com.joel.iaimpbackend.entity.Message;
import com.joel.iaimpbackend.mapper.MessageMapper;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 告警联动站内消息：创建必写；状态实际变化时追加一条。
 *
 * <p>`messages` 无投递对象与告警外键，正文带告警编号便于追溯；`from_account` 取当前登录账号，
 * 无登录上下文（定时任务 / 系统触发）时回落 `system`（该列 NOT NULL）。标题直接复用告警标题
 * （两者上限均为 128）。
 */
@Component
public class AlarmMessageWriter {

    private final MessageMapper messageMapper;
    private final NaturalKeyGenerator generator;

    public AlarmMessageWriter(MessageMapper messageMapper, NaturalKeyGenerator generator) {
        this.messageMapper = messageMapper;
        this.generator = generator;
    }

    public void write(Alarm alarm) {
        write(alarm, null);
    }

    /**
     * @param previousStatus 状态流转前的旧状态；创建场景传 {@code null}（正文不追加流转）
     */
    public void write(Alarm alarm, String previousStatus) {
        if (alarm == null) {
            return;
        }
        Message message = new Message();
        message.setNo(generator.next("messages.no", "messages", "no", "MSG-", 2, false));
        message.setTitle(alarm.getTitle());
        StringBuilder body = new StringBuilder()
                .append("告警 ").append(alarm.getNo())
                .append("｜级别 ").append(alarm.getLevel())
                .append("｜地块 ").append(alarm.getPlotId())
                .append("｜来源 ").append(alarm.getSource())
                .append("｜状态 ").append(alarm.getStatus());
        if (previousStatus != null) {
            body.append("（").append(previousStatus).append(" → ").append(alarm.getStatus()).append("）");
        }
        message.setBody(body.toString());
        message.setTime(LocalDateTime.now());
        message.setLevel(alarm.getLevel());
        message.setRead(false);
        CurrentUser.User user = CurrentUser.get();
        message.setFromAccount(user == null || user.account() == null ? "system" : user.account());
        messageMapper.insert(message);
    }
}
