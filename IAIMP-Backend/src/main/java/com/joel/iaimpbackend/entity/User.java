package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.joel.iaimpbackend.support.StrictIntegerDeserializer;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("users")
public class User {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String account;
    private String password;
    private String portal;
    private String name;
    @TableField("role_id")
    private Long roleId;
    private String phone;
    private String plotScope;
    private String status;
    private String email;
    private String department;
    private String position;
    private String office;
    private String dutyPhone;
    private String bio;
    /** 写入侧只接受 JSON 整数（拒绝小数 / 字符串），范围校验见 SessionTimeout */
    @JsonDeserialize(using = StrictIntegerDeserializer.class)
    private Integer sessionTimeout;
    private Boolean notifySms;
    private Boolean notifyWeekly;
    private Boolean notifyAlarm;
    private String unit;
    private String jurisdiction;
    private String address;
    private String remark;
    private LocalDateTime lastLogin;
    private LocalDate createdAt;
    @Version
    private Integer version;
}
