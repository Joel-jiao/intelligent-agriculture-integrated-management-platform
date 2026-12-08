package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.security.DataScopeService;
import com.joel.iaimpbackend.support.EnvStreamHub;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Set;

/**
 * 环境读数实时推送（SSE）。
 *
 * <p>鉴权走 {@code Authorization: Bearer}（`EventSource` 不能带头，前端用 fetch 流式读取）；
 * 订阅时固化数据范围，农户只收到本人地块的读数。
 */
@RestController
@RequestMapping("/api/v1/iot")
@Tag(name = "环境实时推送")
public class EnvStreamController {

    private final EnvStreamHub streamHub;
    private final DataScopeService dataScope;

    @Value("${app.sse.timeout-ms:0}")
    private long timeoutMs;

    @Value("${app.sse.max-connections:200}")
    private int maxConnections;

    public EnvStreamController(EnvStreamHub streamHub, DataScopeService dataScope) {
        this.streamHub = streamHub;
        this.dataScope = dataScope;
    }

    @GetMapping("/env-stream")
    @Operation(summary = "环境读数实时推送（SSE）")
    public SseEmitter stream() {
        if (streamHub.size() >= maxConnections) {
            throw ApiException.tooManyRequests("实时连接数已达上限，请稍后重试");
        }
        SseEmitter emitter = new SseEmitter(timeoutMs <= 0 ? 0L : timeoutMs);
        Set<Long> scope = dataScope.plotIds();
        streamHub.subscribe(emitter, scope);
        streamHub.sendReady(emitter, scope);
        return emitter;
    }
}
