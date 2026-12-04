package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
@TableName("pesticideLedger")
public class PesticideLedger {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String no;
    private LocalDate date;
    private Long plotId;
    private String crop;
    private String name;
    private BigDecimal amountNum;
    private String amountUnit;
    private String operator;
    private String method;
    private Integer safetyDays;
    private Boolean compliant;
    private String note;
}
