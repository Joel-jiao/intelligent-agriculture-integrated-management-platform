package com.joel.iaimpbackend.common.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * MyBatis-Plus 配置：Mapper 扫描 + 分页 + 乐观锁。
 *
 * <p>列名映射说明：本库列名本身是驼峰（plotScope/plotId/woNo/batchNo…），
 * 因此 {@code map-underscore-to-camel-case} 必须为 false（否则 MyBatis-Plus 会把
 * {@code plotScope} 生成成 {@code plot_scope} 导致 Unknown column）；
 * 下划线列（role_id/from_account）已在实体用 {@code @TableField} 显式指定。
 */
@Configuration
@MapperScan("com.joel.iaimpbackend.mapper")
public class MybatisPlusConfig {

    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        // 分页插件：MySQL 方言
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));
        // 乐观锁插件：配合实体 @Version 注解（version INT 列）
        interceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        return interceptor;
    }
}
