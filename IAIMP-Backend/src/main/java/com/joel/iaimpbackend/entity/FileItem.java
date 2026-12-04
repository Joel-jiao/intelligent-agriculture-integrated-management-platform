package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("files")
public class FileItem {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String no;
    private String name;
    private String type;
    private BigDecimal sizeMB;
    private String uploader;
    private LocalDateTime uploadedAt;
    private String url;
}
