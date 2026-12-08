package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 设备控制命令（启停）：待下发 → 已下发 → 成功 / 失败 / 超时。
 *
 * <p>{@code plotId} / {@code operator} 是快照列；{@code no} 作为回执关联键，
 * 由 {@code NaturalKeyGenerator} 发号。命令生命周期不写入 {@code deviceControlLogs}
 * （该表 {@code result} 只有 成功/失败，仅承载终态留痕）。
 */
@Data
@TableName("deviceCommands")
public class DeviceCommand {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String no;
    private Long deviceId;
    private Long plotId;
    private String action;
    private String status;
    private String operator;
    private LocalDateTime requestedAt;
    private LocalDateTime dispatchedAt;
    private LocalDateTime finishedAt;
    private String resultMessage;
    @Version
    private Integer version;
}
