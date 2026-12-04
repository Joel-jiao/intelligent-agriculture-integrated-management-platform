package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("videoReplays")
public class VideoReplay {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String no;
    private Long cameraId;
    private LocalDateTime start;
    private BigDecimal sizeMB;
    private Integer durationMin;
}
