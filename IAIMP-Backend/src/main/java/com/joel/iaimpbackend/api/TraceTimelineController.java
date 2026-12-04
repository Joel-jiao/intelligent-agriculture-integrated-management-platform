package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.TraceTimeline;
import com.joel.iaimpbackend.mapper.TraceTimelineMapper;import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/trace/timeline")
@Tag(name = "溯源时间线")
public class TraceTimelineController extends BaseCrudController<TraceTimeline> {

    private final TraceTimelineMapper mapper;
    public TraceTimelineController(TraceTimelineMapper mapper) {
        super(mapper);
        this.mapper = mapper;
    }

    @PostMapping
    @Operation(summary = "新增溯源时间线")
    public ApiResult<TraceTimeline> create(@RequestBody TraceTimeline entity) {
        mapper.insert(entity);
        return ApiResult.ok(entity);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新溯源时间线")
    public ApiResult<TraceTimeline> update(@PathVariable Long id, @RequestBody TraceTimeline entity) {
        entity.setId(id);
        if (mapper.updateById(entity) == 0) {
            throw ApiException.notFound("记录不存在");
        }
        return ApiResult.ok(mapper.selectById(id));
    }
}