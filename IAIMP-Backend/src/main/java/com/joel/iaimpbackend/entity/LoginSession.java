package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("loginSessions")
public class LoginSession {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long accountId;
    private String device;
    private String client;
    private String ip;
    private String location;
    private Boolean current;
    private LocalDateTime time;
}
