package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("exportRecords")
public class ExportRecord {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String name;
    @TableField("`format`")
    private String format;
    @TableField("`rows`")
    private Integer rows;
    private String operator;
    private String status;
    private LocalDateTime time;
}
