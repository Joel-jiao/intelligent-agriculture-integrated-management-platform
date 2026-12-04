package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.LinkageStrategy;
import com.joel.iaimpbackend.mapper.LinkageStrategyMapper;
import com.joel.iaimpbackend.support.NaturalKeyGenerator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/control/linkage-strategies")
@Tag(name = "联动策略")
public class LinkageStrategyController extends BaseCrudController<LinkageStrategy> {

    private final LinkageStrategyMapper mapper;    private final NaturalKeyGenerator generator;

    public LinkageStrategyController(LinkageStrategyMapper mapper, NaturalKeyGenerator generator) {
        super(mapper);
        this.mapper = mapper;
        this.generator = generator;
    }

    @PostMapping
    @Operation(summary = "新增联动策略")
    public ApiResult<LinkageStrategy> create(@RequestBody LinkageStrategy entity) {
        entity.setNo(generator.next("linkageStrategies.no", "linkageStrategies", "no", "LS-", 2, false));
        mapper.insert(entity);
        return ApiResult.ok(entity);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新联动策略")
    public ApiResult<LinkageStrategy> update(@PathVariable Long id, @RequestBody LinkageStrategy entity) {
        entity.setId(id);
        if (mapper.updateById(entity) == 0) {
            throw ApiException.notFound("记录不存在");
        }
        return ApiResult.ok(mapper.selectById(id));
    }
}