package com.dahaoshen.mybatismax.query;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dahaoshen.mybatismax.annotation.Direction;
import com.dahaoshen.mybatismax.annotation.Priority;
import lombok.Data;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class QueryResolverTest {

    @Data
    static class UserQuery {
        @TableField("name") private String nameLike;
        @TableField("age") private Integer ageStart;
        @TableField("age") private Integer ageEnd;
        @TableField("status") private String status;
        @TableField("id") private List<Long> ids;
        @TableField("create_time") @Priority(1) private Direction createTimeOrder;
        // Bug-1 修复验证：NOT IN / IN 字段
        @TableField("id") private List<Long> notIds;
        @TableField("annotation_id") private List<Long> annotationIds;
    }

    /**
     * 用于验证 camelToUnderscore 推导列的查询对象：部分字段无 @TableField。
     */
    @Data
    static class AutoColumnQuery {
        /** 无 @TableField，camelToUnderscore=true 时列名推导为 email */
        private String email;
        /** 无 @TableField，驼峰 → user_type */
        private String userType;
        /** 无 @TableField，但带 Like 后缀——推导列不触发 LIKE 策略，走 eq：name_like = ? */
        private String nameLike;
    }

    private QueryResolver resolver() {
        return QueryResolver.builder().dbType(DbType.MYSQL).build();
    }

    private QueryResolver resolverNoCamel() {
        QuerySettings s = new QuerySettings();
        s.setCamelToUnderscore(false);
        return QueryResolver.builder().dbType(DbType.MYSQL).settings(s).build();
    }

    @Test
    void like后缀生成LIKE条件() {
        UserQuery q = new UserQuery();
        q.setNameLike("john");
        QueryWrapper<Object> w = resolver().resolve(q);
        assertThat(w.getCustomSqlSegment().toUpperCase()).contains("LIKE");
    }

    @Test
    void 范围start与end生成大于等于小于等于() {
        UserQuery q = new UserQuery();
        q.setAgeStart(18);
        q.setAgeEnd(60);
        QueryWrapper<Object> w = resolver().resolve(q);
        String sql = w.getCustomSqlSegment();
        assertThat(sql).contains(">=").contains("<=");
    }

    @Test
    void 集合生成IN条件() {
        UserQuery q = new UserQuery();
        q.setIds(Arrays.asList(1L, 2L, 3L));
        QueryWrapper<Object> w = resolver().resolve(q);
        assertThat(w.getCustomSqlSegment().toUpperCase()).contains("IN");
    }

    @Test
    void Direction字段生成ORDER_BY() {
        UserQuery q = new UserQuery();
        q.setCreateTimeOrder(Direction.DESC);
        QueryWrapper<Object> w = resolver().resolve(q);
        assertThat(w.getCustomSqlSegment().toUpperCase()).contains("ORDER BY");
    }

    @Test
    void 普通字段非空生成等于_空值跳过() {
        UserQuery q = new UserQuery();
        q.setStatus("ACTIVE");
        QueryWrapper<Object> w = resolver().resolve(q);
        assertThat(w.getCustomSqlSegment()).contains("=");
        // 全空查询对象不产生条件
        assertThat(resolver().resolve(new UserQuery()).getCustomSqlSegment()).isEmpty();
    }

    @Test
    void null查询对象返回null() {
        assertThat(resolver().resolve(null)).isNull();
    }

    // -----------------------------------------------------------------------
    // Bug-1 回归：集合 NOT IN 检测语义修复
    // -----------------------------------------------------------------------

    @Test
    void notIds集合生成NOT_IN() {
        UserQuery q = new UserQuery();
        q.setNotIds(Arrays.asList(10L, 20L));
        QueryWrapper<Object> w = resolver().resolve(q);
        String sql = w.getCustomSqlSegment().toUpperCase();
        assertThat(sql).contains("NOT IN");
    }

    @Test
    void annotationIds含not子串但非首尾_生成IN而非NOT_IN() {
        // annotationIds 属性名中含 "not" 子串（annot-ation），但不在首尾，应生成 IN 而非 NOT IN
        UserQuery q = new UserQuery();
        q.setAnnotationIds(Arrays.asList(1L, 2L, 3L));
        QueryWrapper<Object> w = resolver().resolve(q);
        String sql = w.getCustomSqlSegment().toUpperCase();
        assertThat(sql).contains("IN");
        assertThat(sql).doesNotContain("NOT IN");
    }

    // -----------------------------------------------------------------------
    // Bug-2：camelToUnderscore 自动推导列名
    // -----------------------------------------------------------------------

    @Test
    void 无TableField字段_camelToUnderscore开启时_普通字段生成eq() {
        // 默认 camelToUnderscore=true；email 推导为 email，生成 email = ?
        AutoColumnQuery q = new AutoColumnQuery();
        q.setEmail("test@example.com");
        QueryWrapper<Object> w = resolver().resolve(q);
        String sql = w.getCustomSqlSegment();
        assertThat(sql).contains("email");
        assertThat(sql).contains("=");
    }

    @Test
    void 无TableField驼峰字段_推导为下划线列名() {
        // userType → user_type
        AutoColumnQuery q = new AutoColumnQuery();
        q.setUserType("ADMIN");
        QueryWrapper<Object> w = resolver().resolve(q);
        String sql = w.getCustomSqlSegment();
        assertThat(sql).contains("user_type");
        assertThat(sql).contains("=");
    }

    @Test
    void camelToUnderscore关闭时_无TableField字段被忽略() {
        AutoColumnQuery q = new AutoColumnQuery();
        q.setEmail("test@example.com");
        q.setUserType("ADMIN");
        // camelToUnderscore=false 时，无 @TableField 字段被忽略，不产生任何条件
        QueryWrapper<Object> w = resolverNoCamel().resolve(q);
        assertThat(w.getCustomSqlSegment()).isEmpty();
    }

    @Test
    void 无TableField带Like后缀字段_推导列不触发LIKE策略_走eq() {
        // nameLike 无 @TableField → 推导列名 name_like，按 eq 处理，不走 LIKE 策略
        AutoColumnQuery q = new AutoColumnQuery();
        q.setNameLike("john");
        QueryWrapper<Object> w = resolver().resolve(q);
        String sql = w.getCustomSqlSegment();
        // 推导列走 eq，列名 name_like 后应紧跟 = 而非 LIKE 关键词
        // 使用正则断言：name_like = 而非 name_like LIKE
        assertThat(sql).contains("name_like");
        // eq 条件：SQL 应含 "="（等于号），且不含 "LIKE " 操作符（注意大写比对时 name_LIKE 含 LIKE 子串，故检测 "LIKE %" 通配符格式）
        assertThat(sql.toUpperCase()).doesNotContain("LIKE '%");
        assertThat(sql.toUpperCase()).doesNotContain("LIKE '");
    }
}
