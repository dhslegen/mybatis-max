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

class QueryWrapperBuilderTest {

    @Data
    static class UserQuery {
        @TableField("name") private String nameLike;
        @TableField("age") private Integer ageStart;
        @TableField("age") private Integer ageEnd;
        @TableField("status") private String status;
        @TableField("id") private List<Long> ids;
        @TableField("create_time") @Priority(1) private Direction createTimeOrder;
    }

    private QueryWrapperBuilder builder() {
        return QueryWrapperBuilder.builder().dbType(DbType.MYSQL).build();
    }

    @Test
    void like后缀生成LIKE条件() {
        UserQuery q = new UserQuery();
        q.setNameLike("john");
        QueryWrapper<Object> w = builder().build(q);
        assertThat(w.getCustomSqlSegment().toUpperCase()).contains("LIKE");
    }

    @Test
    void 范围start与end生成大于等于小于等于() {
        UserQuery q = new UserQuery();
        q.setAgeStart(18);
        q.setAgeEnd(60);
        QueryWrapper<Object> w = builder().build(q);
        String sql = w.getCustomSqlSegment();
        assertThat(sql).contains(">=").contains("<=");
    }

    @Test
    void 集合生成IN条件() {
        UserQuery q = new UserQuery();
        q.setIds(Arrays.asList(1L, 2L, 3L));
        QueryWrapper<Object> w = builder().build(q);
        assertThat(w.getCustomSqlSegment().toUpperCase()).contains("IN");
    }

    @Test
    void Direction字段生成ORDER_BY() {
        UserQuery q = new UserQuery();
        q.setCreateTimeOrder(Direction.DESC);
        QueryWrapper<Object> w = builder().build(q);
        assertThat(w.getCustomSqlSegment().toUpperCase()).contains("ORDER BY");
    }

    @Test
    void 普通字段非空生成等于_空值跳过() {
        UserQuery q = new UserQuery();
        q.setStatus("ACTIVE");
        QueryWrapper<Object> w = builder().build(q);
        assertThat(w.getCustomSqlSegment()).contains("=");
        // 全空查询对象不产生条件
        assertThat(builder().build(new UserQuery()).getCustomSqlSegment()).isEmpty();
    }

    @Test
    void null查询对象返回null() {
        assertThat(builder().build(null)).isNull();
    }
}
