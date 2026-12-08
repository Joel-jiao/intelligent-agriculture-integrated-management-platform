package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("workOrderPhotos")
public class WorkOrderPhoto {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long workOrderId;
    private Long fileId;
    private String uploader;
    private LocalDateTime createdAt;
}
