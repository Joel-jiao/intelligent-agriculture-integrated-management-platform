package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("alarmRules")
public class AlarmRule {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String no;
    private String name;
    private Long plotId;
    private String metric;
    private String operator;
    private BigDecimal thresholdNum;
    private String level;
    private String title;
    private Boolean enabled;
    private Integer cooldownMinutes;
    private LocalDateTime lastTriggered;
    @Version
    private Integer version;
}
