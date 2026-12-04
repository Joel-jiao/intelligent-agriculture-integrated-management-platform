package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("envReadings")
public class EnvReading {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long deviceId;
    private Long plotId;
    private LocalDateTime collectedAt;
    private BigDecimal temperature;
    private BigDecimal humidity;
    private BigDecimal soilTemperature;
    private BigDecimal soilMoisture;
    private BigDecimal co2;
    private BigDecimal light;
    private BigDecimal ph;
    private BigDecimal waterTemperature;
}
