package com.joel.iaimpbackend.support;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * 自然键发号器（替代旧 {@code IdService} 的「主键发号」职责）。
 *
 * <p>新库业务表主键是 BIGINT 自增，无需发号；但业务自然键列（code/woNo/batchNo/no/reportNo）
 * 仍是 UNIQUE 且面向用户展示，须服务端生成，避免前端「长度 + 1」撞号。
 *
 * <p>实现：{@code idSequences} 表按 {@code seqKey} 维护游标，{@code SELECT ... FOR UPDATE}
 * 行锁 + 同事务 +1；游标行缺失时按「目标自然键列的数字后缀最大值」自愈。
 *
 * <p>安全约束：{@code table}/{@code column} 只能来自调用方硬编码常量，绝不可来自请求参数。
 */
@Component
public class NaturalKeyGenerator {

    private static final Logger log = LoggerFactory.getLogger(NaturalKeyGenerator.class);
    private static final DateTimeFormatter DATE_PART = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final JdbcTemplate jdbc;

    public NaturalKeyGenerator(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * @param seqKey {@code idSequences.collection} 的游标键（如 {@code "plots.code"}）
     * @param table  目标表名（常量）
     * @param column 自然键列名（常量）
     */
    @Transactional
    public String next(String seqKey, String table, String column,
                       String prefix, int width, boolean dated) {
        long value;
        try {
            Long current = jdbc.queryForObject(
                    "SELECT `nextValue` FROM `idSequences` WHERE `collection` = ? FOR UPDATE",
                    Long.class, seqKey);
            value = (current == null ? 1L : current + 1L);
            jdbc.update("UPDATE `idSequences` SET `nextValue` = ? WHERE `collection` = ?",
                    value, seqKey);
        } catch (EmptyResultDataAccessException ex) {
            value = maxExisting(table, column) + 1L;
            jdbc.update("INSERT INTO `idSequences` (`collection`, `nextValue`) VALUES (?, ?)",
                    seqKey, value);
        }
        return format(prefix, width, dated, value);
    }

    private long maxExisting(String table, String column) {
        try {
            Long max = jdbc.queryForObject(
                    "SELECT COALESCE(MAX(CAST(SUBSTRING_INDEX(`" + column + "`, '-', -1) AS UNSIGNED)), 0)"
                            + " FROM `" + table + "`",
                    Long.class);
            return max == null ? 0L : max;
        } catch (Exception ex) {
            log.warn("计算 {}.{} 现有最大序号失败，按 0 处理：{}", table, column, ex.getMessage());
            return 0L;
        }
    }

    private String format(String prefix, int width, boolean dated, long value) {
        String body = String.format("%0" + width + "d", value);
        return dated ? prefix + LocalDate.now().format(DATE_PART) + "-" + body : prefix + body;
    }
}
