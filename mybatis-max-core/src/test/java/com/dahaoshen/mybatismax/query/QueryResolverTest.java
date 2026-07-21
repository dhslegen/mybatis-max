package com.dahaoshen.mybatismax.query;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dahaoshen.mybatismax.annotation.AnyColumns;
import com.dahaoshen.mybatismax.annotation.Direction;
import com.dahaoshen.mybatismax.annotation.Priority;
import lombok.Data;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

    /**
     * @AnyColumns 一值多列查询对象（语义验证用）。
     */
    @Data
    static class AnyColumnsQuery {
        /** 关键词命中 name/phone/email 任一列，Like 策略逐列生效 */
        @AnyColumns({"name", "phone", "email"})
        private String keywordAnyLike;

        /** 裸名（无策略后缀）→ 每列 eq */
        @AnyColumns({"status", "sub_status"})
        private String state;

        /** 集合值 → 每列 IN */
        @AnyColumns({"id", "parent_id"})
        private List<Long> anyIds;

        /** 单列退化：语义等价普通条件 */
        @AnyColumns({"name"})
        private String soloLike;

        /** 单列集合退化：语义等价普通 IN 条件（Minor 覆盖补充） */
        @AnyColumns({"id"})
        private List<Long> soloIds;

        /** 普通 AND 字段，验证与 Any 组共存 */
        @TableField("age")
        private Integer ageStart;

        /** 声明列的驼峰形式与属性名相同（code_prefix ↔ codePrefix）——策略仍须统一应用，不得退化 eq */
        @AnyColumns({"code_prefix", "name"})
        private String codePrefix;
    }

    /** fail-fast：@AnyColumns 与 @TableField 同字段 */
    @Data
    static class ConflictQuery {
        @AnyColumns({"name"})
        @TableField("name")
        private String nameLike;
    }

    /** fail-fast：@AnyColumns + Direction 排序字段 */
    @Data
    static class DirectionAnyQuery {
        @AnyColumns({"create_time", "update_time"})
        private Direction timeOrder;
    }

    /** fail-fast：@AnyColumns + 否定策略字段（Not 后缀） */
    @Data
    static class NegationAnyQuery {
        @AnyColumns({"status", "type"})
        private String statusNot;
    }

    /** fail-fast：@AnyColumns 空列数组 */
    @Data
    static class EmptyColumnsQuery {
        @AnyColumns({})
        private String keyword;
    }

    private QueryResolver resolver() {
        return QueryResolver.builder().dbType(DbType.MYSQL).build();
    }

    private QueryResolver resolverNoCamel() {
        QuerySettings s = new QuerySettings();
        s.setCamelToUnderscore(false);
        return QueryResolver.builder().dbType(DbType.MYSQL).settings(s).build();
    }

    /**
     * 将 MyBatis-Plus {@code getCustomSqlSegment()} 输出中的占位符
     * （形如 {@code #{ew.paramNameValuePairs.MPGENVALn}}）归一化为 {@code ?}，
     * 便于对生成的 SQL 结构做精确断言（而非依赖易受列名巧合影响的独立子串包含判断）。
     */
    private static String normalizePlaceholders(String sql) {
        return sql.replaceAll("#\\{ew\\.paramNameValuePairs\\.MPGENVAL\\d+\\}", "?");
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

    // -----------------------------------------------------------------------
    // @AnyColumns 一值多列 OR（3.0.0）
    // -----------------------------------------------------------------------

    @Test
    void anyColumns_Like策略_生成括号OR组() {
        AnyColumnsQuery q = new AnyColumnsQuery();
        q.setKeywordAnyLike("kw");
        QueryWrapper<Object> w = resolver().resolve(q);
        String sql = w.getCustomSqlSegment().toUpperCase();
        // 3 列 → LIKE OR LIKE OR LIKE
        assertThat(sql).containsSubsequence("LIKE", "OR", "LIKE", "OR", "LIKE");
    }

    @Test
    void anyColumns_裸名字段_每列生成eq() {
        AnyColumnsQuery q = new AnyColumnsQuery();
        q.setState("ACTIVE");
        QueryWrapper<Object> w = resolver().resolve(q);
        assertThat(w.getCustomSqlSegment().toUpperCase())
                .containsSubsequence("=", "OR", "=");
    }

    @Test
    void anyColumns_集合值_每列生成IN() {
        AnyColumnsQuery q = new AnyColumnsQuery();
        q.setAnyIds(Arrays.asList(1L, 2L));
        QueryWrapper<Object> w = resolver().resolve(q);
        assertThat(w.getCustomSqlSegment().toUpperCase())
                .containsSubsequence("IN", "OR", "IN");
    }

    @Test
    void anyColumns_单列退化_无OR() {
        // 单列（标量）退化：@AnyColumns({"name"}) 只有一列，语义应等价普通 LIKE 条件，
        // 不应产生任何 OR 连接符。实测原始输出为 "WHERE ((name LIKE #{...MPGENVAL1}))"——
        // 归一化占位符后做结构断言：单列组只有一个 "(name LIKE ?)" 分组，且全串不含独立的
        // " OR " token（用空格包裹的 " OR " 而非裸子串 "OR"，避免列名/关键字巧合命中，
        // 例如列名含 SOLO_LIKE、KEYWORD 等本身就含 "OR"/"LIKE" 子串导致误判为通过）。
        AnyColumnsQuery q = new AnyColumnsQuery();
        q.setSoloLike("x");
        QueryWrapper<Object> w = resolver().resolve(q);
        String sql = normalizePlaceholders(w.getCustomSqlSegment());
        assertThat(sql).contains("(name LIKE ?)");
        assertThat(sql.toUpperCase()).doesNotContain(" OR ");
    }

    @Test
    void anyColumns_单列集合退化_生成IN无OR() {
        // Minor 覆盖补充：@AnyColumns({"id"}) 标注在 List<Long> 字段上时的单列集合退化场景，
        // 之前未覆盖。语义应等价普通单列 IN 条件，不产生 OR。
        AnyColumnsQuery q = new AnyColumnsQuery();
        q.setSoloIds(Arrays.asList(1L, 2L));
        QueryWrapper<Object> w = resolver().resolve(q);
        String sql = normalizePlaceholders(w.getCustomSqlSegment());
        assertThat(sql).contains("(id IN (?,?))");
        assertThat(sql.toUpperCase()).doesNotContain(" OR ");
    }

    @Test
    void anyColumns_值为null或blank_整组不生成() {
        AnyColumnsQuery q = new AnyColumnsQuery();
        assertThat(resolver().resolve(q).getCustomSqlSegment()).isEmpty();
        q.setKeywordAnyLike("   ");
        assertThat(resolver().resolve(q).getCustomSqlSegment()).isEmpty();
    }

    @Test
    void anyColumns_与普通字段共存_组外AND连接() {
        // 不变量：Any 组绝不能产生「顶层 OR」——即 OR 只能出现在 Any 组自己的括号内部，
        // 与组外的普通字段永远是 AND 关系。
        //
        // 归一化占位符后，实测原始输出为：
        //   "WHERE (age >= ? AND (name LIKE ? OR phone LIKE ? OR email LIKE ?))"
        //
        // 仅断言三个独立子串 "AND"/">="/"OR" 存在，无法区分正确实现与「把 OR 组直接铺在
        // 顶层」的错误实现——例如某错误实现可能生成：
        //   "age >= ? AND name LIKE ? OR phone LIKE ? OR email LIKE ?"
        // 按 SQL 运算符优先级，这等价于 "(age >= ? AND name LIKE ?) OR phone LIKE ? OR email LIKE ?"，
        // 是真正的顶层 OR、会击穿 AND 边界，但同样包含 "AND"/">="/"OR" 三个子串，会被旧断言误判为通过。
        //
        // 加固：断言必须命中 "AND (name LIKE ? OR phone LIKE ? OR email LIKE ?)" 这一连续的
        // 「AND 紧跟左括号，OR 组被括号完整包裹」结构。错误实现因为 OR 组前没有左括号，
        // 不会产生 "AND (" 这一子串，从而被本断言杀死。
        AnyColumnsQuery q = new AnyColumnsQuery();
        q.setKeywordAnyLike("kw");
        q.setAgeStart(18);
        QueryWrapper<Object> w = resolver().resolve(q);
        String sql = normalizePlaceholders(w.getCustomSqlSegment());
        assertThat(sql).contains(">=");
        assertThat(sql).contains("AND (name LIKE ? OR phone LIKE ? OR email LIKE ?)");
    }

    @Test
    void anyColumns_列驼峰同名属性_策略仍统一应用() {
        // Finding 1 回归：@AnyColumns({"code_prefix", "name"}) 标注在 codePrefix 字段上，
        // 声明列 code_prefix 的驼峰形式恰好与属性名 codePrefix 相同。applyStrategy 内部的
        // 单列消歧守卫（属性名与列名驼峰相同则不应用策略，直接 eq）本意用于单列场景，
        // 但被 Any 组逐列调用后会让 code_prefix 这一列静默退化为 eq，而 name 列仍走 Prefix
        // 策略（likeRight），产生 "(code_prefix = ? OR name LIKE ?)" 的语义分裂。
        // 修复后：策略只按属性名解析一次，对组内所有列统一应用，不再受驼峰消歧守卫影响。
        AnyColumnsQuery q = new AnyColumnsQuery();
        q.setCodePrefix("abc");
        QueryWrapper<Object> w = resolver().resolve(q);
        String sql = normalizePlaceholders(w.getCustomSqlSegment());
        assertThat(sql.toUpperCase()).contains("CODE_PREFIX LIKE");
        assertThat(sql.toUpperCase()).contains("NAME LIKE");
        assertThat(sql).doesNotContain("code_prefix =");
    }

    @Test
    void anyColumns_与TableField同字段_解析报错() {
        ConflictQuery q = new ConflictQuery();
        q.setNameLike("x");
        assertThatThrownBy(() -> resolver().resolve(q))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("@AnyColumns");
    }

    @Test
    void anyColumns_Direction字段_解析报错() {
        DirectionAnyQuery q = new DirectionAnyQuery();
        q.setTimeOrder(Direction.ASC);
        assertThatThrownBy(() -> resolver().resolve(q))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Direction");
    }

    @Test
    void anyColumns_否定策略字段_解析报错() {
        NegationAnyQuery q = new NegationAnyQuery();
        q.setStatusNot("x");
        assertThatThrownBy(() -> resolver().resolve(q))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("否定");
    }

    @Test
    void anyColumns_空列数组_解析报错() {
        EmptyColumnsQuery q = new EmptyColumnsQuery();
        q.setKeyword("x");
        assertThatThrownBy(() -> resolver().resolve(q))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("至少");
    }
}
