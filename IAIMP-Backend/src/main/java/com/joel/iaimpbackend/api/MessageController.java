package com.joel.iaimpbackend.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.common.result.PageResult;
import com.joel.iaimpbackend.common.security.CurrentUser;
import com.joel.iaimpbackend.entity.Message;
import com.joel.iaimpbackend.mapper.MessageMapper;
import com.joel.iaimpbackend.support.NaturalKeyGenerator;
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

@RestController
@RequestMapping("/api/v1/message/messages")
@Tag(name = "站内消息")
public class MessageController extends BaseCrudController<Message> {

    private static final String PORTAL_APP = "app";

    private final MessageMapper mapper;
    private final NaturalKeyGenerator generator;

    public MessageController(MessageMapper mapper, NaturalKeyGenerator generator) {
        super(mapper);
        this.mapper = mapper;
        this.generator = generator;
    }

    /**
     * 消息可见性：本人定向消息始终可见；全局消息（{@code toAccount=null}）仅农户端可见，
     * 保持 B4「告警消息给农户」语义。按时间倒序返回。
     */
    @Override
    @GetMapping
    @Operation(summary = "分页列表")
    public ApiResult<PageResult<Message>> page(@RequestParam(defaultValue = "1") long page,
                                               @RequestParam(defaultValue = "10") long size) {
        String account = currentAccount();
        if (account == null) {
            return emptyPage(page, size);
        }
        LambdaQueryWrapper<Message> wrapper = new LambdaQueryWrapper<>();
        if (isAppPortal()) {
            wrapper.and(w -> w.isNull(Message::getToAccount).or().eq(Message::getToAccount, account));
        } else {
            wrapper.eq(Message::getToAccount, account);
        }
        wrapper.orderByDesc(Message::getTime).orderByDesc(Message::getId);
        return pageWith(wrapper, page, size);
    }

    @Override
    protected boolean isVisible(Message message) {
        String account = currentAccount();
        if (account == null) {
            return false;
        }
        if (message.getToAccount() == null) {
            return isAppPortal();
        }
        return message.getToAccount().equals(account);
    }

    @PostMapping
    @Operation(summary = "新增站内消息")
    public ApiResult<Message> create(@RequestBody Message entity) {
        entity.setNo(generator.next("messages.no", "messages", "no", "MSG-", 2, false));
        mapper.insert(entity);
        return ApiResult.ok(entity);
    }

    /**
     * 只允许改已读状态：其它字段（收件人 / 来源 / 分类 / 正文）一律忽略，避免越权改写。
     * 详情 / 删除的可见性由基类 {@link #isVisible} 兜底。
     */
    @PatchMapping("/{id}")
    @Operation(summary = "更新站内消息（仅已读状态）")
    public ApiResult<Message> update(@PathVariable Long id, @RequestBody Message entity) {
        Message existing = mapper.selectById(id);
        if (existing == null) {
            throw ApiException.notFound("记录不存在");
        }
        if (!isVisible(existing)) {
            throw ApiException.forbidden("无权访问该数据");
        }
        if (entity.getRead() == null) {
            return ApiResult.ok(existing);
        }
        Message patch = new Message();
        patch.setId(id);
        patch.setRead(entity.getRead());
        patch.setVersion(entity.getVersion());
        assertUpdated(mapper.updateById(patch), id);
        return ApiResult.ok(mapper.selectById(id));
    }

    private static boolean isAppPortal() {
        CurrentUser.User user = CurrentUser.get();
        return user != null && PORTAL_APP.equals(user.portal());
    }

    private static String currentAccount() {
        CurrentUser.User user = CurrentUser.get();
        return user == null ? null : user.account();
    }
}
