package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.common.security.CurrentUser;
import com.joel.iaimpbackend.entity.ExportRecord;
import com.joel.iaimpbackend.mapper.ExportRecordMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/v1/system/export-records")
@Tag(name = "导出记录")
public class ExportRecordController extends BaseCrudController<ExportRecord> {

    private final ExportRecordMapper mapper;
    public ExportRecordController(ExportRecordMapper mapper) {
        super(mapper);
        this.mapper = mapper;
    }

    /**
     * 新增导出记录（前端 CSV/Excel 导出留痕）。
     *
     * <p>status / operator / time 由服务端补齐：`status` 列有 CHECK 约束
     * （待处理/进行中/已完成/失败），历史上前端传 `成功` 会直接违反 CHECK 落 500；
     * operator 取当前登录用户，不接受请求体伪造。请求体只需 name / format / rows。
     */
    @PostMapping
    @Operation(summary = "新增导出记录")
    public ApiResult<ExportRecord> create(@RequestBody ExportRecord entity) {
        if (entity == null || entity.getName() == null || entity.getName().isBlank()) {
            throw ApiException.badRequest("缺少导出文件名");
        }
        entity.setStatus("已完成");
        entity.setOperator(currentOperator());
        entity.setTime(LocalDateTime.now());
        mapper.insert(entity);
        return ApiResult.ok(entity);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新导出记录")
    public ApiResult<ExportRecord> update(@PathVariable Long id, @RequestBody ExportRecord entity) {
        entity.setId(id);
        if (mapper.updateById(entity) == 0) {
            throw ApiException.notFound("记录不存在");
        }
        return ApiResult.ok(mapper.selectById(id));
    }

    private static String currentOperator() {
        CurrentUser.User user = CurrentUser.get();
        return user != null && user.name() != null && !user.name().isBlank() ? user.name() : "系统";
    }
}
