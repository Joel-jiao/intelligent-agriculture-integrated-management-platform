package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import lombok.Data;

@Data
// autoResultMap：让 sections 的 JacksonTypeHandler 在查询时也生效（否则读回 JSON 字符串）
@TableName(value = "screenConfig", autoResultMap = true)
public class ScreenConfig {
    @TableId(type = IdType.AUTO)
    private Long id;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private Object sections;
    @TableField("`interval`")
    private Integer interval;
    private String theme;
    private String resolution;
    private String defaultScope;
}
