package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("recalls")
public class Recall {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String no;
    private Long batchId;
    private String crop;
    private String reason;
    private String level;
    private LocalDateTime createdAt;
    private Integer affected;
    private Integer recovered;
    private String status;
    @Version
    private Integer version;
}
