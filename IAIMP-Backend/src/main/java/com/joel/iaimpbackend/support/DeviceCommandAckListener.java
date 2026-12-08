package com.joel.iaimpbackend.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 回执监听：解析 MQTT 回执 {@code {commandId,result,message}} 并交给命令服务落终态。
 *
 * <p>用 Spring 事件与订阅器解耦（订阅器 → 命令服务直接注入会形成循环依赖）。
 */
@Component
public class DeviceCommandAckListener {

    private static final Logger log = LoggerFactory.getLogger(DeviceCommandAckListener.class);

    private final ObjectMapper mapper;
    private final DeviceCommandService service;

    public DeviceCommandAckListener(ObjectMapper mapper, DeviceCommandService service) {
        this.mapper = mapper;
        this.service = service;
    }

    @EventListener
    public void onAck(DeviceCommandAckEvent event) {
        if (event == null || event.payload() == null || event.payload().isBlank()) {
            log.warn("设备回执为空，已忽略");
            return;
        }
        try {
            JsonNode node = mapper.readTree(event.payload());
            JsonNode idNode = node.get("commandId");
            if (idNode == null || idNode.isNull()) {
                log.warn("设备回执缺少 commandId：{}", event.payload());
                return;
            }
            long commandId = idNode.asLong();
            if (commandId <= 0) {
                log.warn("设备回执 commandId 非法：{}", event.payload());
                return;
            }
            String result = text(node, "result");
            String message = text(node, "message");
            service.ack(commandId, result, message);
        } catch (Exception ex) {
            log.warn("设备回执处理失败：{}（原文：{}）", ex.getMessage(), event.payload());
        }
    }

    private String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }
}
