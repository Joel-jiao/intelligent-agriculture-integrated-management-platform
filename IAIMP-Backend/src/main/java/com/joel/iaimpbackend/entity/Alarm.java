package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("alarms")
public class Alarm {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String no;
    private String level;
    private String title;
    private String source;
    private Long deviceId;
    private Long plotId;
    private LocalDateTime createdAt;
    private String status;
    private BigDecimal valueNum;
    private BigDecimal thresholdNum;
    private Long handlerId;
    @Version
    private Integer version;
}
