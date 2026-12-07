package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.Inspection;
import com.joel.iaimpbackend.entity.TraceTimeline;
import com.joel.iaimpbackend.mapper.InspectionMapper;
import com.joel.iaimpbackend.mapper.TraceTimelineMapper;
import com.joel.iaimpbackend.support.NaturalKeyGenerator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/trace/inspections")
@Tag(name = "检测报告")
public class InspectionController extends BaseCrudController<Inspection> {

    private final InspectionMapper mapper;
    private final TraceTimelineMapper timelineMapper;
    private final NaturalKeyGenerator generator;

    public InspectionController(InspectionMapper mapper, TraceTimelineMapper timelineMapper,
                                NaturalKeyGenerator generator) {
        super(mapper);
        this.mapper = mapper;
        this.timelineMapper = timelineMapper;
        this.generator = generator;
    }

    @PostMapping
    @Operation(summary = "新增检测报告")
    @Transactional
    public ApiResult<Inspection> create(@RequestBody Inspection entity) {
        entity.setReportNo(generator.next("inspections.reportNo", "inspections", "reportNo", "RPT-", 2, false));
        mapper.insert(entity);

        // 自动写时间线：每份报告一条「质量检测」节点（reportNo 唯一，不做去重）
        if (entity.getBatchId() != null) {
            TraceTimeline node = new TraceTimeline();
            node.setBatchId(entity.getBatchId());
            node.setDate(entity.getTestedAt() == null ? LocalDate.now() : entity.getTestedAt());
            node.setTitle("质量检测");
            String desc = "报告 " + entity.getReportNo() + "：" + entity.getResult();
            if (entity.getAgency() != null && !entity.getAgency().isBlank()) {
                desc += "（机构：" + entity.getAgency() + "）";
            }
            node.setDesc(desc);
            timelineMapper.insert(node);
        }
        return ApiResult.ok(entity);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新检测报告")
    public ApiResult<Inspection> update(@PathVariable Long id, @RequestBody Inspection entity) {
        entity.setId(id);
        if (mapper.updateById(entity) == 0) {
            throw ApiException.notFound("记录不存在");
        }
        return ApiResult.ok(mapper.selectById(id));
    }
}