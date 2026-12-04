package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("batches")
public class Batch {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String batchNo;
    private Long plotId;
    private String crop;
    private String variety;
    private LocalDate plantedAt;
    private LocalDateTime harvestedAt;
    private String operator;
    private BigDecimal weight;
    private String weightUnit;
    private String grade;
    private String origin;
    private Long farmerId;
    private String warehouseStatus;
    private String status;
    @Version
    private Integer version;
}
