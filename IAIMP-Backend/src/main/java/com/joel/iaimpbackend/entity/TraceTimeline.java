package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;

@Data
@TableName("traceTimeline")
public class TraceTimeline {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long batchId;
    private LocalDate date;
    private String title;
    @TableField("`desc`")
    private String desc;
}
