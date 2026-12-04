package com.joel.iaimpbackend.common.security;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.joel.iaimpbackend.entity.Plot;
import com.joel.iaimpbackend.entity.User;
import com.joel.iaimpbackend.mapper.PlotMapper;
import com.joel.iaimpbackend.mapper.UserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 数据隔离：农户只能看到「自己地块」范围内的数据。
 *
 * <p>依据 {@code users.plotScope}（如 {@code P-02、P-06} 或 {@code 全部地块}），
 * 因为地块自然键是 {@code plots.code}，这里把范围解析成编码集合后，
 * 再映射为地块主键 {@code id} 集合（各业务表外键 {@code plotId} 引用主键）。
 *
 * <p>找不到账号时返回空集（安全侧失败），管理员 / 运维 / 监管返回 {@code null}（不过滤）。
 */
@Service
public class DataScopeService {

    private static final Logger log = LoggerFactory.getLogger(DataScopeService.class);
    private static final String ALL = "全部";

    private final UserMapper userMapper;
    private final PlotMapper plotMapper;

    public DataScopeService(UserMapper userMapper, PlotMapper plotMapper) {
        this.userMapper = userMapper;
        this.plotMapper = plotMapper;
    }

    public boolean isFarmer() {
        CurrentUser.User user = CurrentUser.get();
        return user != null && "app".equals(user.portal());
    }

    /**
     * @return {@code null} 表示不过滤；否则为允许的地块主键 {@code id} 集合（可能为空集）
     */
    public Set<Long> plotIds() {
        CurrentUser.User user = CurrentUser.get();
        if (user == null || !"app".equals(user.portal())) {
            return null;
        }
        User db = userMapper.selectOne(
                new LambdaQueryWrapper<User>().eq(User::getAccount, user.account()));
        if (db == null) {
            log.warn("农户 {} 在 users 表中不存在，按无可见数据处置", user.account());
            return Set.of();
        }
        String scope = db.getPlotScope() == null ? "" : db.getPlotScope();
        if (scope.contains(ALL)) {
            return plotMapper.selectList(null).stream()
                    .map(Plot::getId).collect(Collectors.toSet());
        }
        Set<String> codes = new LinkedHashSet<>();
        Arrays.stream(scope.split("[、,，;；\\s]+"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .forEach(codes::add);
        if (codes.isEmpty()) {
            log.warn("农户 {} 的 plotScope 为空（原始值：{}），按无可见数据处置", user.account(), scope);
            return Set.of();
        }
        return plotMapper.selectList(
                        new LambdaQueryWrapper<Plot>().in(Plot::getCode, codes))
                .stream().map(Plot::getId).collect(Collectors.toSet());
    }

    /** 写操作前校验：目标地块主键必须落在本人范围内 */
    public void assertPlotAllowed(Long plotId) {
        Set<Long> scope = plotIds();
        if (scope == null) {
            return;
        }
        if (plotId == null || !scope.contains(plotId)) {
            throw com.joel.iaimpbackend.common.exception.ApiException
                    .forbidden("无权操作其他农户的地块数据");
        }
    }
}
