package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("devices")
public class Device {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String no;
    private String name;
    private String type;
    private Long plotId;
    private String status;
    private LocalDateTime lastSeen;
    private String protocol;
    private BigDecimal power;
    private Integer battery;
    private String topic;
    private String resolution;
    private Integer collectInterval;
    @Version
    private Integer version;
}
