package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("linkageLogs")
public class LinkageLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long strategyId;
    private String detail;
    private String result;
    private LocalDateTime time;
}
