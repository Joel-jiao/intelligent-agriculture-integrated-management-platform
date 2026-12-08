package com.joel.iaimpbackend.support;

import com.joel.iaimpbackend.common.exception.ApiException;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * 业务状态机：约束核心表 {@code status} 的合法流转。
 *
 * <p>语义：同值放行；from 未登记放行（历史脏值不阻断）；非法跳变抛 400。
 * 规则集中在本类，新增状态枚举时**必须**同步这里。
 */
@Component
public class StateMachine {

    private static final Map<String, Map<String, Set<String>>> RULES = Map.of(
            "workOrders", Map.of(
                    "待接单", Set.of("进行中"),
                    "进行中", Set.of("待验收"),
                    "待验收", Set.of("已完成", "进行中"),
                    "已完成", Set.of()),
            "alarms", Map.of(
                    "待确认", Set.of("处置中", "已归档"),
                    "处置中", Set.of("已归档"),
                    "已归档", Set.of()),
            "batches", Map.of(
                    "待赋码", Set.of("已赋码", "已召回"),
                    "已赋码", Set.of("已召回"),
                    "已召回", Set.of()),
            "recalls", Map.of(
                    "通知中", Set.of("召回中", "已完成"),
                    "召回中", Set.of("已完成"),
                    "已完成", Set.of()),
            "traceCodes", Map.of(
                    "已赋码", Set.of("已打印", "已作废"),
                    "已打印", Set.of("已作废"),
                    "已作废", Set.of()),
            "deviceCommands", Map.of(
                    "待下发", Set.of("已下发", "失败"),
                    "已下发", Set.of("成功", "失败", "超时"),
                    "成功", Set.of(),
                    "失败", Set.of(),
                    "超时", Set.of()));

    public void assertTransition(String table, String from, String to) {
        Map<String, Set<String>> transitions = RULES.get(table);
        if (transitions == null) {
            return;
        }
        String current = from == null ? "" : from.trim();
        String target = to == null ? "" : to.trim();
        if (target.isEmpty() || target.equals(current)) {
            return;
        }
        Set<String> allowed = transitions.get(current);
        if (allowed == null) {
            return;
        }
        if (allowed.contains(target)) {
            return;
        }
        String options = allowed.isEmpty()
                ? "该状态已是终态，不允许再变更"
                : "允许的目标：" + String.join(" / ", new LinkedHashSet<>(allowed));
        throw ApiException.badRequest(
                "状态不允许从「" + current + "」直接变为「" + target + "」；" + options);
    }
}
