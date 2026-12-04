package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("park")
public class Park {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String name;
    private String shortName;
    private String location;
    private Integer area;
    private String manager;
}
