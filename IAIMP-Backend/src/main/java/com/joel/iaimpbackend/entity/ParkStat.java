package com.joel.iaimpbackend.entity;

import lombok.Data;

/** 园区统计视图（vw_parkStat） */
@Data
public class ParkStat {
    private Long plotCount;
    private Long farmerCount;
    private Long deviceCount;
    private Long onlineDeviceCount;
}
