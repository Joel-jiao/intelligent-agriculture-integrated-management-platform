package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("energyReadings")
public class EnergyReading {
    @TableId(type = IdType.AUTO)
    private Long id;
    private LocalDate period;
    private BigDecimal water;
    private BigDecimal electric;
    private LocalDateTime createdAt;
}
