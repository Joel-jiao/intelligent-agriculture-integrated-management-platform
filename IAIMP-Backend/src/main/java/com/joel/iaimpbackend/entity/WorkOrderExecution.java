package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("workOrderExecutions")
public class WorkOrderExecution {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long workOrderId;
    private String type;
    private LocalDateTime checkinTime;
    private BigDecimal lat;
    private BigDecimal lng;
    private BigDecimal distanceNum;
    private String distanceUnit;
    private BigDecimal hours;
    private Long materialId;
    private String materialName;
    private BigDecimal amount;
    private String amountUnit;
    private LocalDateTime createdAt;
}
