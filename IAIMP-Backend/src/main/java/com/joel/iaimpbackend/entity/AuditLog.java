package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("auditLogs")
public class AuditLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String logType;
    private Long accountId;
    private String name;
    private String action;
    private String module;
    private String ip;
    private String result;
    private String detail;
    private LocalDateTime time;
}
