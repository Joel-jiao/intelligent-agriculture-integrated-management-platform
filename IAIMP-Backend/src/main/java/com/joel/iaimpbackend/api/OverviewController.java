package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.ParkStat;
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

    private final ParkStatMapper parkStatMapper;
    private final JdbcTemplate jdbc;

    public OverviewController(ParkStatMapper parkStatMapper, JdbcTemplate jdbc) {
        this.parkStatMapper = parkStatMapper;
        this.jdbc = jdbc;
    }

    @GetMapping("/park/overview")
    @Operation(summary = "园区概览", description = "公开接口：实时统计（园区静态信息由前端常量提供）")
    public ApiResult<Map<String, Object>> parkOverview() {
        ParkStat stat = parkStatMapper.selectOne();
        return ApiResult.ok(Map.of("stat", stat));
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
