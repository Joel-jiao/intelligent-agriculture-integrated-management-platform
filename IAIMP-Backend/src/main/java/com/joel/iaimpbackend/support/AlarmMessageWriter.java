package com.joel.iaimpbackend.support;

import com.joel.iaimpbackend.entity.Alarm;
import org.springframework.stereotype.Component;

/**
 * 告警联动站内消息：创建必写；状态实际变化时追加一条。
 *
 * <p>消息统一由 {@link NotificationWriter} 落库；告警消息保持 B4 语义：{@code toAccount=null}
 * （全局可见）、{@code category=告警}、正文带告警编号便于追溯。
 */
@Component
public class AlarmMessageWriter {

    private final NotificationWriter notificationWriter;

    public AlarmMessageWriter(NotificationWriter notificationWriter) {
        this.notificationWriter = notificationWriter;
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
        StringBuilder body = new StringBuilder()
                .append("告警 ").append(alarm.getNo())
                .append("｜级别 ").append(alarm.getLevel())
                .append("｜地块 ").append(alarm.getPlotId())
                .append("｜来源 ").append(alarm.getSource())
                .append("｜状态 ").append(alarm.getStatus());
        if (previousStatus != null) {
            body.append("（").append(previousStatus).append(" → ").append(alarm.getStatus()).append("）");
        }
        notificationWriter.send(null, "告警", alarm.getLevel(), alarm.getTitle(), body.toString());
    }
}
