package com.joel.iaimpbackend.common.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 定时任务开关：告警引擎等后台任务依赖此处的 {@code @EnableScheduling}。
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
