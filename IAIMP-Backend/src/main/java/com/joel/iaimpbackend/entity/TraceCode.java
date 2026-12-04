package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("traceCodes")
public class TraceCode {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String code;
    private Long batchId;
    private Integer seq;
    private String status;
    private Integer scans;
    private LocalDateTime printedAt;
    private LocalDateTime createdAt;
}
