# CLAUDE.md

mybatis-max — MyBatis-Plus 增强库：声明式 Query 对象解析（QueryResolver）+ 一站式 Service 基类（IMaxService / MaxServiceImpl）+ 开箱即用幂等（基于 max-lock）。发布于 Maven Central（groupId `com.dahaoshen`）。

## 构建与测试

```bash
# ⚠️ 必须 JDK 17（机器默认 JDK 8 的 javadoc 不认 --release 标记）
export JAVA_HOME=~/.sdkman/candidates/java/17.0.16-tem
mvn clean install   # 全 7 模块；测试含 H2 集成测试，无需外部数据库/Redis
```

代码本体是 Java 8 语法（`maven.compiler.release=8`），不得使用 Java 9+ API。

## 模块

| 模块 | 职责 |
|---|---|
| mybatis-max-bom | 依赖版本清单 |
| mybatis-max-annotation | `Direction` / `@Priority` / `@AnyColumns`（零依赖） |
| mybatis-max-core | `QueryResolver`、方言 SPI、条件策略 SPI |
| mybatis-max-extension | `IMaxService`、`MaxServiceImpl`、幂等 |
| mybatis-max-boot-starter | Spring Boot 2.x 自动装配 |
| mybatis-max-spring-boot3-starter | Spring Boot 3.x 自动装配 |

## 版本与发布

- 版本由根 pom `<revision>` 统一管理（flatten-maven-plugin），全模块同版
- 发布：`mvn clean deploy -Prelease`（GPG loopback 签名 + central-publishing autoPublish；凭证在 `~/.m2/settings.xml`，严禁打印或提交）
- Central 不可覆盖：任何更新必须升版本号；流程为 push main → 注解 tag `vX.Y.Z` → deploy
- 依赖 `com.dahaoshen:max-lock-core`（Central 已有版本自动拉取；同时本地改 max-lock 时才需先 `mvn install`）

## 约定

- 中文 javadoc，`@author zhaowenhao`，`@since` 日期
- OR 表达边界（3.0.0 定案）：Query 对象只表达顶层 AND + `@AnyColumns` 括号内列维 OR；更复杂 OR 走 `getWrapper()` 逃生舱，禁止再引入分组注解 / 多 Query 参数 / 包装层方案
- samples 在独立仓库 mybatis-max-samples，发版并确认 Central 可见后同步其 `max.version`
