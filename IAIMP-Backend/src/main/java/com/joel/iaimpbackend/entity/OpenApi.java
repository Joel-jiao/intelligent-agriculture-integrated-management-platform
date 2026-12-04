package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("openApis")
public class OpenApi {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String no;
    private String name;
    private String path;
    private String method;
    private String target;
    private Boolean enabled;
    @TableField("`key`")
    private String key;
    private String scope;
    private LocalDateTime updatedAt;
    @Version
    private Integer version;
}
