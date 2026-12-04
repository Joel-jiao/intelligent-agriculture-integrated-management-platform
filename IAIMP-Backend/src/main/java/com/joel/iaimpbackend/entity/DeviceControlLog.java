package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("deviceControlLogs")
public class DeviceControlLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long deviceId;
    private String action;
    private String result;
    private String operator;
    private LocalDateTime time;
}
