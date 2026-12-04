package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("systemSettings")
public class SystemSettings {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Boolean backupEnabled;
    private String backupFrequency;
    private Integer backupKeep;
}
