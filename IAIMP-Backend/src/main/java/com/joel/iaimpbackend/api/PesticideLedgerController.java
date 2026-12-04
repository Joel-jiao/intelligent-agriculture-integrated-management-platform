package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.PesticideLedger;
import com.joel.iaimpbackend.mapper.PesticideLedgerMapper;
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
@RequestMapping("/api/v1/quality/pesticide-ledger")
@Tag(name = "农药台账")
public class PesticideLedgerController extends BaseCrudController<PesticideLedger> {

    private final PesticideLedgerMapper mapper;    private final NaturalKeyGenerator generator;

    public PesticideLedgerController(PesticideLedgerMapper mapper, NaturalKeyGenerator generator) {
        super(mapper);
        this.mapper = mapper;
        this.generator = generator;
    }

    @PostMapping
    @Operation(summary = "新增农药台账")
    public ApiResult<PesticideLedger> create(@RequestBody PesticideLedger entity) {
        entity.setNo(generator.next("pesticideLedger.no", "pesticideLedger", "no", "PL-", 2, false));
        mapper.insert(entity);
        return ApiResult.ok(entity);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新农药台账")
    public ApiResult<PesticideLedger> update(@PathVariable Long id, @RequestBody PesticideLedger entity) {
        entity.setId(id);
        if (mapper.updateById(entity) == 0) {
            throw ApiException.notFound("记录不存在");
        }
        return ApiResult.ok(mapper.selectById(id));
    }
}