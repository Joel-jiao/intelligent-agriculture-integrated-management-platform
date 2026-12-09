package com.joel.iaimpbackend.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.common.result.PageResult;
import com.joel.iaimpbackend.common.security.DataScopeService;
import com.joel.iaimpbackend.entity.Message;
import com.joel.iaimpbackend.entity.User;
import com.joel.iaimpbackend.entity.WorkOrder;
import com.joel.iaimpbackend.entity.WorkOrderPhoto;
import com.joel.iaimpbackend.mapper.UserMapper;
import com.joel.iaimpbackend.mapper.WorkOrderMapper;
import com.joel.iaimpbackend.mapper.WorkOrderPhotoMapper;
import com.joel.iaimpbackend.support.NaturalKeyGenerator;
import com.joel.iaimpbackend.support.NotificationWriter;
import com.joel.iaimpbackend.support.StateMachine;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.format.DateTimeFormatter;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/farm/work-orders")
@Tag(name = "农事工单")
public class WorkOrderController extends BaseCrudController<WorkOrder> {

    private static final Set<String> URGEABLE_STATUS = Set.of("待接单", "进行中", "待验收");
    private static final DateTimeFormatter MINUTE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final WorkOrderMapper mapper;
    private final WorkOrderPhotoMapper photoMapper;
    private final UserMapper userMapper;
    private final NaturalKeyGenerator generator;
    private final StateMachine stateMachine;
    private final DataScopeService dataScope;
    private final NotificationWriter notificationWriter;

    public WorkOrderController(WorkOrderMapper mapper, WorkOrderPhotoMapper photoMapper,
                               UserMapper userMapper, NaturalKeyGenerator generator,
                               StateMachine stateMachine, DataScopeService dataScope,
                               NotificationWriter notificationWriter) {
        super(mapper);
        this.mapper = mapper;
        this.photoMapper = photoMapper;
        this.userMapper = userMapper;
        this.generator = generator;
        this.stateMachine = stateMachine;
        this.dataScope = dataScope;
        this.notificationWriter = notificationWriter;
    }

    /** 农户只看本人地块工单 */
    @Override
    @GetMapping
    @Operation(summary = "分页列表")
    public ApiResult<PageResult<WorkOrder>> page(@RequestParam(defaultValue = "1") long page,
                                                 @RequestParam(defaultValue = "10") long size) {
        Set<Long> scope = dataScope.plotIds();
        if (scope != null && scope.isEmpty()) {
            return emptyPage(page, size);
        }
        LambdaQueryWrapper<WorkOrder> wrapper = new LambdaQueryWrapper<>();
        if (scope != null) {
            wrapper.in(WorkOrder::getPlotId, scope);
        }
        return pageWith(wrapper, page, size);
    }

    @Override
    protected boolean isVisible(WorkOrder order) {
        Set<Long> scope = dataScope.plotIds();
        return scope == null || scope.contains(order.getPlotId());
    }

    @PostMapping
    @Operation(summary = "新增工单")
    public ApiResult<WorkOrder> create(@RequestBody WorkOrder order) {
        order.setWoNo(generator.next("workOrders.woNo", "workOrders", "woNo", "WO-", 2, true));
        mapper.insert(order);
        return ApiResult.ok(order);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新工单（状态流转受状态机约束）")
    public ApiResult<WorkOrder> update(@PathVariable Long id, @RequestBody WorkOrder order) {
        WorkOrder existing = mapper.selectById(id);
        if (existing == null) {
            throw ApiException.notFound("记录不存在");
        }
        // 农户只能操作本人 plotScope 内工单；管理员等不过滤
        dataScope.assertPlotAllowed(existing.getPlotId());
        if (order.getStatus() != null) {
            stateMachine.assertTransition("workOrders", existing.getStatus(), order.getStatus());
            // 提交验收门禁：必须至少上传 1 张现场照片（页面文案已承诺）
            if ("待验收".equals(order.getStatus()) && photoMapper.selectCount(
                    new LambdaQueryWrapper<WorkOrderPhoto>().eq(WorkOrderPhoto::getWorkOrderId, id)) == 0) {
                throw ApiException.badRequest("提交验收前需至少上传 1 张现场照片");
            }
        }
        order.setId(id);
        assertUpdated(mapper.updateById(order), id);
        return ApiResult.ok(mapper.selectById(id));
    }

    /**
     * 催办：给执行人发一条站内消息（定向 {@code toAccount}）。
     * 已完成的工单不再催办；执行人缺失 / 停用时 400，避免产生无人可收的消息。
     */
    @PostMapping("/{id}/urge")
    @Operation(summary = "催办工单（向执行人发送站内消息）")
    public ApiResult<Message> urge(@PathVariable Long id) {
        WorkOrder order = mapper.selectById(id);
        if (order == null) {
            throw ApiException.notFound("记录不存在");
        }
        if (order.getStatus() == null || !URGEABLE_STATUS.contains(order.getStatus())) {
            throw ApiException.badRequest("该工单当前状态无需催办");
        }
        User assignee = order.getAssigneeId() == null ? null : userMapper.selectById(order.getAssigneeId());
        if (assignee == null || !"启用".equals(assignee.getStatus())) {
            throw ApiException.badRequest("工单未分配有效的执行人，无法催办");
        }
        String deadline = order.getDeadline() == null ? "未设置" : order.getDeadline().format(MINUTE);
        String body = "工单 " + order.getWoNo() + "｜" + order.getTitle()
                + "｜截止 " + deadline + "｜地块 " + order.getPlotId() + "，请尽快处理";
        Message message = notificationWriter.send(assignee.getAccount(), "工单", "重要",
                "工单催办：" + order.getWoNo(), body);
        return ApiResult.ok(message);
    }
}
