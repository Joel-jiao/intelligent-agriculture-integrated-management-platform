package com.joel.iaimpbackend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("workOrders")
public class WorkOrder {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String woNo;
    private String title;
    private Long plotId;
    private String crop;
    private String type;
    private Long assigneeId;
    private String phone;
    private LocalDateTime createdAt;
    private LocalDateTime deadline;
    private String status;
    private String priority;
    private Integer progress;
    private String requirement;
    @Version
    private Integer version;
}
