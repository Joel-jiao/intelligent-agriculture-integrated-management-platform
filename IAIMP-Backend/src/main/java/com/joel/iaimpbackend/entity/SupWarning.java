package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("supWarnings")
public class SupWarning {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String no;
    private String title;
    private String type;
    private String entity;
    private String level;
    private LocalDateTime createdAt;
    private String status;
    @Version
    private Integer version;
}
