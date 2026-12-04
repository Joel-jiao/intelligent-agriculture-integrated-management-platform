package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("dict_items")
public class DictItem {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long dictId;
    private String itemCode;
    private String itemLabel;
    private Integer sortNo;
}
