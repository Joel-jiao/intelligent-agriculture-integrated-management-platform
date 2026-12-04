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
import java.time.LocalDateTime;

@Data
@TableName("farmerPlots")
public class FarmerPlot {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long ownerId;
    private Long plotId;
    private String name;
    private String crop;
    private String variety;
    private BigDecimal area;
    private String greenhouse;
    private LocalDate plantedAt;
    private LocalDate expectedHarvest;
    private String auditStatus;
    private Boolean boundaryClosed;
    private String rejectReason;
    private LocalDateTime submittedAt;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private Object polygon;
    @Version
    private Integer version;
}
