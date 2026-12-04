package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.Park;
import com.joel.iaimpbackend.entity.ParkStat;
import com.joel.iaimpbackend.mapper.ParkMapper;
import com.joel.iaimpbackend.mapper.ParkStatMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "园区概览")
public class OverviewController {

    private final ParkMapper parkMapper;
    private final ParkStatMapper parkStatMapper;
    private final JdbcTemplate jdbc;

    public OverviewController(ParkMapper parkMapper, ParkStatMapper parkStatMapper, JdbcTemplate jdbc) {
        this.parkMapper = parkMapper;
        this.parkStatMapper = parkStatMapper;
        this.jdbc = jdbc;
    }

    @GetMapping("/park/overview")
    @Operation(summary = "园区概览", description = "公开接口：园区信息 + 实时统计")
    public ApiResult<Map<String, Object>> parkOverview() {
        Park park = parkMapper.selectById(1L);
        ParkStat stat = parkStatMapper.selectOne();
        Map<String, Object> result = new java.util.HashMap<>();
        result.put("park", park);
        result.put("stat", stat);
        return ApiResult.ok(result);
    }

    @GetMapping("/system/info")
    @Operation(summary = "系统信息", description = "公开接口：版本与数据库体积")
    public ApiResult<Map<String, Object>> systemInfo() {
        long sizeMb = -1;
        try {
            Long mb = jdbc.queryForObject(
                    "SELECT COALESCE(ROUND(SUM(data_length + index_length) / 1024 / 1024), 0) "
                            + "FROM information_schema.tables WHERE table_schema = DATABASE()",
                    Long.class);
            sizeMb = mb == null ? -1 : mb;
        } catch (Exception ignored) {
        }
        return ApiResult.ok(Map.of("version", "v1", "databaseSizeMb", sizeMb));
    }
}
