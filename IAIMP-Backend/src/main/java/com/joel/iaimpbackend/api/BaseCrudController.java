package com.joel.iaimpbackend.api;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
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

import java.util.Collections;

/**
 * 通用只读/删除基类：为单一实体提供分页列表、详情、删除。
 * {@code create}/{@code update} 因需自然键生成与业务规则，由各控制器自写（避免泛型擦除导致覆写歧义）。
 *
 * <p>数据权限：子类可覆写 {@link #isVisible(Object)} 与列表方法，用 {@link #pageWith} /
 * {@link #emptyPage} 按登录用户的数据范围过滤；默认不过滤，非农户端行为不变。
 */
public abstract class BaseCrudController<T> {

    private static final long MAX_PAGE_SIZE = 100;

    private final BaseMapper<T> mapper;

    protected BaseCrudController(BaseMapper<T> mapper) {
        this.mapper = mapper;
    }

    @GetMapping
    @Operation(summary = "分页列表")
    public ApiResult<PageResult<T>> page(@RequestParam(defaultValue = "1") long page,
                                         @RequestParam(defaultValue = "10") long size) {
        return pageWith(new QueryWrapper<>(), page, size);
    }

    /** 带数据范围条件的统一分页：total 由分页插件按条件计算 */
    protected ApiResult<PageResult<T>> pageWith(Wrapper<T> wrapper, long page, long size) {
        IPage<T> p = mapper.selectPage(newPage(page, size), wrapper);
        return ApiResult.ok(PageResult.of(p));
    }

    /** 数据范围为空集时返回空分页，避免 {@code IN ()} 语法错误或退化为全量 */
    protected ApiResult<PageResult<T>> emptyPage(long page, long size) {
        Page<T> p = newPage(page, size);
        p.setRecords(Collections.emptyList());
        p.setTotal(0);
        return ApiResult.ok(PageResult.of(p));
    }

    /** 当前登录用户是否可见该行；默认 true，农户端相关控制器按 plotScope 覆写 */
    protected boolean isVisible(T entity) {
        return true;
    }

    @GetMapping("/{id}")
    @Operation(summary = "查询详情")
    public ApiResult<T> get(@PathVariable Long id) {
        T entity = mapper.selectById(id);
        if (entity == null) {
            throw ApiException.notFound("记录不存在");
        }
        if (!isVisible(entity)) {
            throw ApiException.forbidden("无权访问该数据");
        }
        return ApiResult.ok(entity);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "删除")
    public ApiResult<Void> delete(@PathVariable Long id) {
        T entity = mapper.selectById(id);
        if (entity == null) {
            throw ApiException.notFound("记录不存在");
        }
        if (!isVisible(entity)) {
            throw ApiException.forbidden("无权删除该数据");
        }
        if (mapper.deleteById(id) == 0) {
            throw ApiException.notFound("记录不存在");
        }
        return ApiResult.ok();
    }

    protected BaseMapper<T> mapper() {
        return mapper;
    }

    private Page<T> newPage(long page, long size) {
        return new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), MAX_PAGE_SIZE));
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
