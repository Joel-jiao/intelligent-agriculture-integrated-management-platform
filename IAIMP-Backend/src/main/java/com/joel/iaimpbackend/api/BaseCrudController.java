package com.joel.iaimpbackend.api;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.common.result.PageResult;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 通用只读/删除基类：为单一实体提供分页列表、详情、删除。
 * {@code create}/{@code update} 因需自然键生成与业务规则，由各控制器自写（避免泛型擦除导致覆写歧义）。
 */
public abstract class BaseCrudController<T> {

    private final BaseMapper<T> mapper;

    protected BaseCrudController(BaseMapper<T> mapper) {
        this.mapper = mapper;
    }

    @GetMapping
    @Operation(summary = "分页列表")
    public ApiResult<PageResult<T>> page(@RequestParam(defaultValue = "1") long page,
                                         @RequestParam(defaultValue = "10") long size) {
        IPage<T> p = mapper.selectPage(new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100)),
                new QueryWrapper<>());
        return ApiResult.ok(PageResult.of(p));
    }

    @GetMapping("/{id}")
    @Operation(summary = "查询详情")
    public ApiResult<T> get(@PathVariable Long id) {
        T entity = mapper.selectById(id);
        if (entity == null) {
            throw ApiException.notFound("记录不存在");
        }
        return ApiResult.ok(entity);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "删除")
    public ApiResult<Void> delete(@PathVariable Long id) {
        if (mapper.deleteById(id) == 0) {
            throw ApiException.notFound("记录不存在");
        }
        return ApiResult.ok();
    }

    protected BaseMapper<T> mapper() {
        return mapper;
    }

    /**
     * 更新结果判定：影响 0 行时区分「记录不存在」（404）与「版本冲突」（409）。
     * 乐观锁只在实体带 {@code @Version} 且请求体带版本号时生效，因此该分支只在并发冲突时命中。
     */
    protected void assertUpdated(int rows, Long id) {
        if (rows > 0) {
            return;
        }
        if (mapper.selectById(id) != null) {
            throw ApiException.conflict("记录已被他人修改，请刷新后重试");
        }
        throw ApiException.notFound("记录不存在");
    }
}
