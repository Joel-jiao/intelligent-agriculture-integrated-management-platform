package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("messages")
public class Message {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String no;
    private String title;
    private String body;
    private LocalDateTime time;
    private String level;
    @TableField("`read`")
    private Boolean read;
    @TableField("from_account")
    private String fromAccount;
    @Version
    private Integer version;
}
