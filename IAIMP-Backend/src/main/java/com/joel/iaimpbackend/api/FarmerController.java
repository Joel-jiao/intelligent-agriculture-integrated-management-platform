package com.joel.iaimpbackend.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.common.security.CurrentUser;
import com.joel.iaimpbackend.common.security.DataScopeService;
import com.joel.iaimpbackend.entity.Batch;
import com.joel.iaimpbackend.entity.User;
import com.joel.iaimpbackend.mapper.BatchMapper;
import com.joel.iaimpbackend.mapper.UserMapper;
import com.joel.iaimpbackend.support.NaturalKeyGenerator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/farmer")
@Tag(name = "农户自助")
public class FarmerController {

    private final BatchMapper batchMapper;
    private final UserMapper userMapper;
    private final NaturalKeyGenerator generator;
    private final DataScopeService dataScope;

    public FarmerController(BatchMapper batchMapper, UserMapper userMapper,
                            NaturalKeyGenerator generator, DataScopeService dataScope) {
        this.batchMapper = batchMapper;
        this.userMapper = userMapper;
        this.generator = generator;
        this.dataScope = dataScope;
    }

    @PostMapping("/trace-submissions")
    @Operation(summary = "扫码录入（采收 + 批次）", description = "同事务原子写入一条待赋码批次")
    @Transactional
    public ApiResult<Batch> submitTrace(@RequestBody Batch batch) {
        CurrentUser.User current = CurrentUser.get();
        if (current == null) {
            throw ApiException.unauthorized("未登录");
        }
        if (batch.getPlotId() == null) {
            throw ApiException.badRequest("缺少地块编号");
        }
        // 农户只能给本人 plotScope 内的地块录入批次
        dataScope.assertPlotAllowed(batch.getPlotId());
        User farmer = userMapper.selectOne(
                new LambdaQueryWrapper<User>().eq(User::getAccount, current.account()));
        batch.setBatchNo(generator.next("batches.batchNo", "batches", "batchNo", "TB-", 2, false));
        batch.setFarmerId(farmer == null ? null : farmer.getId());
        batch.setStatus("待赋码");
        batchMapper.insert(batch);
        return ApiResult.ok(batch);
    }
}
