package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;

@Data
@TableName("inspections")
public class Inspection {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String reportNo;
    private Long batchId;
    private String crop;
    private String agency;
    private LocalDate testedAt;
    private String pesticide;
    private String heavyMetal;
    private String result;
    private String file;
}
