package com.joel.iaimpbackend.support;

import jakarta.annotation.PreDestroy;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * MQTT 环境采集订阅者。
 *
 * <p>异步连接 + 10s 重试：broker 未启动不影响应用启动，恢复后自动重连并恢复订阅。
 * 遥测报文交给 {@link EnvIngestService}，按 {@code devices.topic} 定位设备；
 * 命令主题（{@code iot/cmd/**}）必须先从采集链路分流，否则会被当成坏读数刷 WARN：
 * 回执主题发布 {@link DeviceCommandAckEvent}，其余命令前缀直接忽略。
 * 单实例假设：多实例会各自订阅并重复入库。
 */
@Component
@ConditionalOnProperty(name = "app.mqtt.enabled", havingValue = "true")
public class MqttEnvSubscriber {

    private static final Logger log = LoggerFactory.getLogger(MqttEnvSubscriber.class);

    private final EnvIngestService ingestService;
    private final ApplicationEventPublisher publisher;
    private final ScheduledExecutorService connector = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "mqtt-env-connector");
        thread.setDaemon(true);
        return thread;
    });

    @Value("${app.mqtt.url:tcp://127.0.0.1:1883}")
    private String url;

    @Value("${app.mqtt.client-id:iaimp-backend}")
    private String clientId;

    @Value("${app.mqtt.username:}")
    private String username;

    @Value("${app.mqtt.password:}")
    private String password;

    @Value("${app.mqtt.topic:iot/#}")
    private String topic;

    @Value("${app.mqtt.qos:0}")
    private int qos;

    @Value("${app.mqtt.command-topic-prefix:iot/cmd}")
    private String commandTopicPrefix = "iot/cmd";

    @Value("${app.mqtt.command-ack-topic:iot/cmd/ack}")
    private String commandAckTopic = "iot/cmd/ack";

    private volatile MqttClient client;

    public MqttEnvSubscriber(EnvIngestService ingestService, ApplicationEventPublisher publisher) {
        this.ingestService = ingestService;
        this.publisher = publisher;
    }

    @jakarta.annotation.PostConstruct
    public void start() {
        connector.scheduleWithFixedDelay(this::ensureConnected, 0, 10, TimeUnit.SECONDS);
    }

    public boolean isConnected() {
        MqttClient current = client;
        return current != null && current.isConnected();
    }

    public void publish(String topicName, String payload) {
        MqttClient current = client;
        if (current == null || !current.isConnected() || topicName == null || topicName.isBlank()) {
            return;
        }
        try {
            MqttMessage message = new MqttMessage(payload.getBytes(StandardCharsets.UTF_8));
            message.setQos(Math.max(0, Math.min(qos, 1)));
            current.publish(topicName, message);
        } catch (Exception ex) {
            log.warn("MQTT 发布失败 topic={}：{}", topicName, ex.getMessage());
        }
    }

    private void ensureConnected() {
        try {
            if (client != null && client.isConnected()) {
                return;
            }
            if (client == null) {
                String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
                client = new MqttClient(url, clientId + "-" + suffix, new MemoryPersistence());
                client.setCallback(new MqttCallbackExtended() {
                    @Override
                    public void connectComplete(boolean reconnect, String serverURI) {
                        log.info("MQTT 已连接 {}（重连={}），开始订阅 {}", serverURI, reconnect, topic);
                        subscribe();
                    }

                    @Override
                    public void connectionLost(Throwable cause) {
                        log.warn("MQTT 连接断开：{}", cause == null ? "unknown" : cause.getMessage());
                    }

                    @Override
                    public void messageArrived(String incomingTopic, MqttMessage message) {
                        String payload = new String(message.getPayload(), StandardCharsets.UTF_8);
                        try {
                            if (isCommandAckTopic(incomingTopic)) {
                                publisher.publishEvent(new DeviceCommandAckEvent(payload));
                                return;
                            }
                            if (isCommandTopic(incomingTopic)) {
                                // 本服务自己发布的命令：不回灌采集链路
                                return;
                            }
                            ingestService.ingest(incomingTopic, payload);
                        } catch (Exception ex) {
                            log.warn("MQTT 报文处理失败 topic={}：{}", incomingTopic, ex.getMessage());
                        }
                    }

                    @Override
                    public void deliveryComplete(IMqttDeliveryToken token) {
                        // 只订阅、不依赖投递回执
                    }
                });
            }
            MqttConnectOptions options = new MqttConnectOptions();
            options.setAutomaticReconnect(true);
            options.setCleanSession(true);
            options.setConnectionTimeout(5);
            options.setKeepAliveInterval(30);
            if (username != null && !username.isBlank()) {
                options.setUserName(username);
            }
            if (password != null && !password.isBlank()) {
                options.setPassword(password.toCharArray());
            }
            client.connect(options);
        } catch (Exception ex) {
            log.warn("MQTT 连接失败（10s 后重试）：{}", ex.getMessage());
        }
    }

    private boolean isCommandAckTopic(String incomingTopic) {
        return commandAckTopic != null && !commandAckTopic.isBlank()
                && commandAckTopic.equals(incomingTopic);
    }

    private boolean isCommandTopic(String incomingTopic) {
        if (commandTopicPrefix == null || commandTopicPrefix.isBlank()) {
            return false;
        }
        return incomingTopic.equals(commandTopicPrefix)
                || incomingTopic.startsWith(commandTopicPrefix + "/");
    }

    private void subscribe() {
        try {
            if (client != null && client.isConnected()) {
                client.subscribe(topic, Math.max(0, Math.min(qos, 1)));
                log.info("MQTT 订阅成功：{}", topic);
            }
        } catch (MqttException ex) {
            log.warn("MQTT 订阅失败：{}", ex.getMessage());
        }
    }

    @PreDestroy
    public void stop() {
        connector.shutdownNow();
        try {
            if (client != null) {
                if (client.isConnected()) {
                    client.disconnect();
                }
                client.close();
            }
        } catch (Exception ex) {
            log.debug("MQTT 关闭异常：{}", ex.getMessage());
        }
    }
}
