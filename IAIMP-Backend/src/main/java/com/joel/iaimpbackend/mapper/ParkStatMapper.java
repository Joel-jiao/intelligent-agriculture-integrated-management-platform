package com.joel.iaimpbackend.mapper;

import com.joel.iaimpbackend.entity.ParkStat;
import org.apache.ibatis.annotations.Select;

/** 园区统计视图（只读） */
public interface ParkStatMapper {

    @Select("SELECT * FROM vw_parkStat LIMIT 1")
    ParkStat selectOne();
}
