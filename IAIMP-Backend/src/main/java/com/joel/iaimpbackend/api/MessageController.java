package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.Message;
import com.joel.iaimpbackend.mapper.MessageMapper;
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
@RequestMapping("/api/v1/message/messages")
@Tag(name = "站内消息")
public class MessageController extends BaseCrudController<Message> {

    private final MessageMapper mapper;    private final NaturalKeyGenerator generator;

    public MessageController(MessageMapper mapper, NaturalKeyGenerator generator) {
        super(mapper);
        this.mapper = mapper;
        this.generator = generator;
    }

    @PostMapping
    @Operation(summary = "新增站内消息")
    public ApiResult<Message> create(@RequestBody Message entity) {
        entity.setNo(generator.next("messages.no", "messages", "no", "MSG-", 2, false));
        mapper.insert(entity);
        return ApiResult.ok(entity);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新站内消息")
    public ApiResult<Message> update(@PathVariable Long id, @RequestBody Message entity) {
        entity.setId(id);
        assertUpdated(mapper.updateById(entity), id);
        return ApiResult.ok(mapper.selectById(id));
    }
}