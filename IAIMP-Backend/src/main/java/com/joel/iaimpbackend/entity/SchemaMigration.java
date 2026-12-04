package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("schemaMigrations")
public class SchemaMigration {
    @TableId(type = IdType.INPUT)
    private String filename;
    private LocalDateTime appliedAt;
}
