package com.joel.iaimpbackend.support;

/**
 * 设备命令回执事件：由 {@link MqttEnvSubscriber} 在回执主题上发布，
 * 经监听器转交 {@link DeviceCommandService#ack}，避免订阅器与命令服务互相注入形成循环依赖。
 *
 * @param payload 回执 JSON 原文（{@code {commandId,result,message}}）
 */
public record DeviceCommandAckEvent(String payload) {
}
