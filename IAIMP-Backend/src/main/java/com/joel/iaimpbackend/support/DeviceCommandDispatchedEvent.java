package com.joel.iaimpbackend.support;

/**
 * 命令已下发事件：命令置「已下发」后广播，供演示模拟器等旁路监听；
 * 真实设备回执仍走 MQTT 回执主题。
 */
public record DeviceCommandDispatchedEvent(Long commandId, String no, Long deviceId, String action) {
}
