package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("idSequences")
public class IdSequence {
    @TableId(type = IdType.INPUT)
    private String collection;
    private Long nextValue;
}
