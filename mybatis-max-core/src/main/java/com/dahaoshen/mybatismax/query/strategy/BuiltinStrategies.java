package com.dahaoshen.mybatismax.query.strategy;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dahaoshen.mybatismax.query.QueryContext;

import java.util.regex.Pattern;

/**
 * 13 个内置条件策略实现。
 * 每个策略用 static final 缓存 Pattern，避免重复编译正则表达式。
 * order 不变式：
 * <ul>
 *   <li>exclusiveRangeStart(10) / exclusiveRangeEnd(11) 先于 rangeStart(50) / rangeEnd(51)</li>
 *   <li>方言策略 fulltext(20) / jsonContains(21) / findInSet(22) / decrypt(23) 先于通用策略</li>
 *   <li>notLike(30) 先于 like(40)</li>
 *   <li>not(60) 在最后</li>
 * </ul>
 *
 * @author zhaowenhao
 * @since 2026-06-12
 */
final class BuiltinStrategies {

    private BuiltinStrategies() {
        throw new IllegalStateException("Utility class");
    }

    // -----------------------------------------------------------------------
    // order = 10：排除下限（>）
    // -----------------------------------------------------------------------
    static final class ExclusiveRangeStartStrategy implements ConditionStrategy {
        static final Pattern PATTERN = Pattern.compile(
                "(.+(start|lower|min|from)ec)|((start|lower|min|from)ec.+)",
                Pattern.CASE_INSENSITIVE);

        @Override
        public String key() { return "exclusiveRangeStart"; }

        @Override
        public int order() { return 10; }

        @Override
        public boolean supports(String propertyName, Object value) {
            return PATTERN.matcher(propertyName).matches();
        }

        @Override
        public void apply(QueryWrapper<?> wrapper, String column, Object value, QueryContext ctx) {
            wrapper.gt(column, value);
        }
    }

    // -----------------------------------------------------------------------
    // order = 11：排除上限（<）
    // -----------------------------------------------------------------------
    static final class ExclusiveRangeEndStrategy implements ConditionStrategy {
        static final Pattern PATTERN = Pattern.compile(
                "(.+(end|upper|max|to)ec)|((end|upper|max|to)ec.+)",
                Pattern.CASE_INSENSITIVE);

        @Override
        public String key() { return "exclusiveRangeEnd"; }

        @Override
        public int order() { return 11; }

        @Override
        public boolean supports(String propertyName, Object value) {
            return PATTERN.matcher(propertyName).matches();
        }

        @Override
        public void apply(QueryWrapper<?> wrapper, String column, Object value, QueryContext ctx) {
            wrapper.lt(column, value);
        }
    }

    // -----------------------------------------------------------------------
    // order = 20：全文检索（方言）
    // -----------------------------------------------------------------------
    static final class FulltextStrategy implements ConditionStrategy {
        static final Pattern PATTERN = Pattern.compile(
                "(.+(fulltext))|((fulltext).+)",
                Pattern.CASE_INSENSITIVE);

        @Override
        public String key() { return "fulltext"; }

        @Override
        public int order() { return 20; }

        @Override
        public boolean supports(String propertyName, Object value) {
            return PATTERN.matcher(propertyName).matches();
        }

        @Override
        public void apply(QueryWrapper<?> wrapper, String column, Object value, QueryContext ctx) {
            ctx.getDialect().applyFullTextSearch(wrapper, column, value, ctx);
        }
    }

    // -----------------------------------------------------------------------
    // order = 21：JSON 包含（方言）
    // -----------------------------------------------------------------------
    static final class JsonContainsStrategy implements ConditionStrategy {
        static final Pattern PATTERN = Pattern.compile(
                "(.+(jsonContains))|((jsonContains).+)",
                Pattern.CASE_INSENSITIVE);

        @Override
        public String key() { return "jsonContains"; }

        @Override
        public int order() { return 21; }

        @Override
        public boolean supports(String propertyName, Object value) {
            return PATTERN.matcher(propertyName).matches();
        }

        @Override
        public void apply(QueryWrapper<?> wrapper, String column, Object value, QueryContext ctx) {
            ctx.getDialect().applyJsonContains(wrapper, column, value, ctx);
        }
    }

    // -----------------------------------------------------------------------
    // order = 22：集合查找（方言）
    // -----------------------------------------------------------------------
    static final class FindInSetStrategy implements ConditionStrategy {
        static final Pattern PATTERN = Pattern.compile(
                "(.+(findInSet))|((findInSet).+)",
                Pattern.CASE_INSENSITIVE);

        @Override
        public String key() { return "findInSet"; }

        @Override
        public int order() { return 22; }

        @Override
        public boolean supports(String propertyName, Object value) {
            return PATTERN.matcher(propertyName).matches();
        }

        @Override
        public void apply(QueryWrapper<?> wrapper, String column, Object value, QueryContext ctx) {
            ctx.getDialect().applyFindInSet(wrapper, column, value, ctx);
        }
    }

    // -----------------------------------------------------------------------
    // order = 23：AES 解密（方言）
    // -----------------------------------------------------------------------
    static final class DecryptStrategy implements ConditionStrategy {
        static final Pattern PATTERN = Pattern.compile(
                "(.+(decrypt))|((decrypt).+)",
                Pattern.CASE_INSENSITIVE);

        @Override
        public String key() { return "decrypt"; }

        @Override
        public int order() { return 23; }

        @Override
        public boolean supports(String propertyName, Object value) {
            return PATTERN.matcher(propertyName).matches();
        }

        @Override
        public void apply(QueryWrapper<?> wrapper, String column, Object value, QueryContext ctx) {
            ctx.getDialect().applyAesDecrypt(wrapper, column, value, ctx);
        }
    }

    // -----------------------------------------------------------------------
    // order = 30：否定模糊（NOT LIKE）
    // -----------------------------------------------------------------------
    static final class NotLikeStrategy implements ConditionStrategy {
        static final Pattern PATTERN = Pattern.compile(
                "(.+(not)(like|matches|match))|((not)(like|matches|match).+)",
                Pattern.CASE_INSENSITIVE);

        @Override
        public String key() { return "notLike"; }

        @Override
        public int order() { return 30; }

        @Override
        public boolean supports(String propertyName, Object value) {
            return PATTERN.matcher(propertyName).matches();
        }

        @Override
        public void apply(QueryWrapper<?> wrapper, String column, Object value, QueryContext ctx) {
            wrapper.notLike(column, value);
        }
    }

    // -----------------------------------------------------------------------
    // order = 31：前缀匹配（LIKE '?%'）
    // -----------------------------------------------------------------------
    static final class PrefixStrategy implements ConditionStrategy {
        static final Pattern PATTERN = Pattern.compile(
                "(.+(prefix))|((prefix).+)",
                Pattern.CASE_INSENSITIVE);

        @Override
        public String key() { return "prefix"; }

        @Override
        public int order() { return 31; }

        @Override
        public boolean supports(String propertyName, Object value) {
            return PATTERN.matcher(propertyName).matches();
        }

        @Override
        public void apply(QueryWrapper<?> wrapper, String column, Object value, QueryContext ctx) {
            wrapper.likeRight(column, value);
        }
    }

    // -----------------------------------------------------------------------
    // order = 32：后缀匹配（LIKE '%?'）
    // -----------------------------------------------------------------------
    static final class SuffixStrategy implements ConditionStrategy {
        static final Pattern PATTERN = Pattern.compile(
                "(.+(suffix))|((suffix).+)",
                Pattern.CASE_INSENSITIVE);

        @Override
        public String key() { return "suffix"; }

        @Override
        public int order() { return 32; }

        @Override
        public boolean supports(String propertyName, Object value) {
            return PATTERN.matcher(propertyName).matches();
        }

        @Override
        public void apply(QueryWrapper<?> wrapper, String column, Object value, QueryContext ctx) {
            wrapper.likeLeft(column, value);
        }
    }

    // -----------------------------------------------------------------------
    // order = 40：模糊查询（LIKE '%?%'）
    // -----------------------------------------------------------------------
    static final class LikeStrategy implements ConditionStrategy {
        static final Pattern PATTERN = Pattern.compile(
                "(.+(like|matches|match))|((like|matches|match).+)",
                Pattern.CASE_INSENSITIVE);

        @Override
        public String key() { return "like"; }

        @Override
        public int order() { return 40; }

        @Override
        public boolean supports(String propertyName, Object value) {
            return PATTERN.matcher(propertyName).matches();
        }

        @Override
        public void apply(QueryWrapper<?> wrapper, String column, Object value, QueryContext ctx) {
            wrapper.like(column, value);
        }
    }

    // -----------------------------------------------------------------------
    // order = 50：范围下限（>=）
    // -----------------------------------------------------------------------
    static final class RangeStartStrategy implements ConditionStrategy {
        static final Pattern PATTERN = Pattern.compile(
                "(.+(start|lower|min|from))|((start|lower|min|from).+)",
                Pattern.CASE_INSENSITIVE);

        @Override
        public String key() { return "rangeStart"; }

        @Override
        public int order() { return 50; }

        @Override
        public boolean supports(String propertyName, Object value) {
            return PATTERN.matcher(propertyName).matches();
        }

        @Override
        public void apply(QueryWrapper<?> wrapper, String column, Object value, QueryContext ctx) {
            wrapper.ge(column, value);
        }
    }

    // -----------------------------------------------------------------------
    // order = 51：范围上限（<=）
    // -----------------------------------------------------------------------
    static final class RangeEndStrategy implements ConditionStrategy {
        static final Pattern PATTERN = Pattern.compile(
                "(.+(end|upper|max|to))|((end|upper|max|to).+)",
                Pattern.CASE_INSENSITIVE);

        @Override
        public String key() { return "rangeEnd"; }

        @Override
        public int order() { return 51; }

        @Override
        public boolean supports(String propertyName, Object value) {
            return PATTERN.matcher(propertyName).matches();
        }

        @Override
        public void apply(QueryWrapper<?> wrapper, String column, Object value, QueryContext ctx) {
            wrapper.le(column, value);
        }
    }

    // -----------------------------------------------------------------------
    // order = 60：否定（!=）
    // -----------------------------------------------------------------------
    static final class NotStrategy implements ConditionStrategy {
        static final Pattern PATTERN = Pattern.compile(
                "(.+(not))|((not).+)",
                Pattern.CASE_INSENSITIVE);

        @Override
        public String key() { return "not"; }

        @Override
        public int order() { return 60; }

        @Override
        public boolean supports(String propertyName, Object value) {
            return PATTERN.matcher(propertyName).matches();
        }

        @Override
        public void apply(QueryWrapper<?> wrapper, String column, Object value, QueryContext ctx) {
            wrapper.ne(column, value);
        }
    }
}
