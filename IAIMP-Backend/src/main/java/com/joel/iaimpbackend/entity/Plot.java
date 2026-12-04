package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
@TableName("plots")
public class Plot {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String code;
    private String name;
    private String crop;
    private String variety;
    private BigDecimal area;
    private String greenhouse;
    private String stage;
    private String soil;
    private String manager;
    private LocalDate plantedAt;
    private LocalDate expectedHarvest;
    private String status;
    private String color;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private Object polygon;
    @Version
    private Integer version;
}
