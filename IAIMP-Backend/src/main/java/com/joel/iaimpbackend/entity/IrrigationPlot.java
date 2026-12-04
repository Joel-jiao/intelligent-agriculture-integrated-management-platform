package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("irrigationPlots")
public class IrrigationPlot {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String no;
    private Long plotId;
    private Integer moisture;
    private Integer planned;
    private String status;
    private LocalDateTime lastRun;
}
