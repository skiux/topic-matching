# 0001 版本基线

- 状态：已接受
- 日期：2026-12-12
- 类型：技术
- 关联：评审意见第 8 节、ENG-10；需求文档 §8.1

## 背景

需求文档 v1.2 的技术栈写的是 Java、Spring Boot、JDK 17、MyBatis、MySQL 8.0、Vue + Element。截至 2026-12：

- MySQL 8.0 已于 2026-04-30 停止支持；
- Spring Boot 3.5 的免费维护已于 2026-06-30 结束；
- “Vue、Element”按字面是已经停止维护的 Vue 2 + Element UI。

开发机是 macOS（Apple silicon），部署目标是一台 Linux 服务器。

## 考虑过的方案

- JDK 21 或 25：支持期更长，生产环境中 21 的使用最多。最终保留需求中的 17：它是 Spring Boot 4 的最低要求，Temurin 17 至少维护到 2029-01，足以覆盖本项目周期。
- Spring Boot 3.5：生态资料多，但已没有免费补丁，不适合新项目。

## 决策

| 组件 | 版本 | 说明 |
| --- | --- | --- |
| JDK | Eclipse Temurin 17 | 开发、CI、生产用同一发行版 |
| Spring Boot | 4.2.x 最新补丁 | 由 Boot 管理 Spring Framework、Spring Security、Jackson 3、Flyway、MySQL Connector/J、HikariCP、JUnit 的版本 |
| MyBatis | mybatis-spring-boot-starter 4.1.0 | 不在 Boot 的依赖管理中，手动声明版本。它基于 Boot 4.1.0 构建；以第一个 Mapper 集成测试作为与 Boot 4.2 的兼容性冒烟测试，不通过则回退到 Boot 4.1.x |
| MySQL | 8.4 LTS | 本机、CI、生产使用同一补丁版本 |
| 接口文档 | springdoc-openapi 3.2.x | M3 引入 |
| 导入文件的读取 | Apache POI 6.0.x（poi-ooxml）、Apache Commons CSV 1.14.x | M3 引入。不在 Boot 的依赖管理中，手动声明版本。POI 6 要求 JDK 17 以上 |
| Node.js | 24 LTS | 本机已安装 24.19；24 的维护期到 2028-04，覆盖本项目周期。26 LTS 作为升级路径 |
| 前端 | Vue 3.5、Element Plus 2.14、Vite、Pinia、Vue Router | 用 create-vue 初始化；TypeScript 锁定在 create-vue 生成的 6.0.x |
| 构建工具 | Maven Wrapper、npm | 本机不单独安装 Maven；CI 用 `npm ci` |

开工时各版本线取最新补丁。升级补丁版本不需要新的决策记录；更换主版本或次版本线需要。

## 后果

- 按 Spring Boot 2.x 经验写的代码有几处会失效：`javax.*` 改为 `jakarta.*`、Security 的配置方式、Jackson 3 的包名、已删除的 `@MockBean`、改名为 `spring-boot-starter-webmvc` 的 Web starter。查资料时以官方文档和迁移指南为准。
- MyBatis starter 与 Boot 4.2 之间有小的兼容风险，已有回退方案。
- 需求文档 v2.0 按本记录修订 §8.1 的版本表和开发环境描述。
