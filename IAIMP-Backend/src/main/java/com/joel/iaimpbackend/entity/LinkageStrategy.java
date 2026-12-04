package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("linkageStrategies")
public class LinkageStrategy {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String no;
    private String name;
    private Long plotId;
    private BigDecimal tempMin;
    private BigDecimal tempMax;
    private BigDecimal humidityMin;
    private BigDecimal humidityMax;
    private BigDecimal soilMin;
    private BigDecimal soilMax;
    private String action;
    @TableField("`window`")
    private String window;
    private Boolean enabled;
    private LocalDateTime lastTriggered;
}
