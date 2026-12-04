package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

@Data
@TableName("dictTypes")
public class DictType {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String code;
    private String name;
    @TableField("`desc`")
    private String desc;
    @Version
    private Integer version;
}
