# TUTORIAL p1-02：第一条业务闭环（上传音频 → 存库 → 列表）

> 第一课做完了"能跑通的骨架"。这一课让它有**真实业务**：
> 选一个音频文件 → 传到后端 → 文件落盘 → 数据库有记录 → 页面能列出来。

---

## 0. 本课目标与边界

**要完成的一条链路**：

```text
浏览器选文件
  → POST /api/tracks（multipart）
  → 后端存到 backend/storage/audio/
  → 写一条记录进 MySQL
  → GET /api/tracks 返回列表
  → 页面表格展示
```

**本课不做**（留给第三课）：

- 音频解码、波形、chroma、定调、和弦识别
- 分页、搜索、删除、鉴权

**端口**：你自己把后端改成了 **8089**，前端代理也指向 8089。本课全部按 **8089** 写。

**路径约定**：本课所有路径都从项目根目录 `~/myrepo/Tonika/` 算起。
凡是"新建文件"，都写**从项目根开始的完整路径**（例如 `backend/src/main/java/io/tonika/track/Track.java`），
不写 `track/Track.java` 这种要靠猜的短路径。

---

## 1. 开工前自查

### 1.1 MySQL 起没起

MySQL 不是"跟着项目自动起"的，它是独立的后台服务。查状态：

```bash
brew services list | grep mysql
```

期望看到（第二列是 `started`）：

```text
mysql@8.4   started   simon  ~/Library/LaunchAgents/homebrew.mxcl.mysql@8.4.plist
```

**没起就起（一次即可，之后开机自启）：**

```bash
brew services start mysql@8.4
```

**确认能连：**

```bash
mysql -u root -e "select version();"
# 期望：8.4.x
```

**确认库存在：**

```bash
mysql -u root -e "show databases;" | grep tonika
```

没有 `tonika` 就建一个：

```bash
mysql -u root -e "CREATE DATABASE IF NOT EXISTS tonika DEFAULT CHARSET utf8mb4 COLLATE utf8mb4_unicode_ci;"
```

常驻命令速查：

| 目的 | 命令 |
|---|---|
| 看状态 | `brew services list \| grep mysql` |
| 启动 | `brew services start mysql@8.4` |
| 停止 | `brew services stop mysql@8.4` |
| 重启 | `brew services restart mysql@8.4` |

常见故障：

| 现象 | 原因 | 处理 |
|---|---|---|
| `Formula mysql@8.4 is not installed` | 还没装 | 回第一课：`brew install mysql@8.4` |
| `Can't connect to local MySQL server` | 服务没起 | `brew services start mysql@8.4` |
| `Address already in use (3306)` | 端口被别的进程占了 | `lsof -ti:3306 \| xargs kill` |

### 1.2 后端起得来（8089）

```bash
cd ~/myrepo/Tonika/backend
./mvnw spring-boot:run
```

另开终端：

```bash
curl localhost:8089/api/ping
# 期望：{"code":0,"message":"ok","data":{...}}
```

### 1.3 前端起得来，代理通

```bash
cd ~/myrepo/Tonika/frontend
pnpm dev
```

另开终端：

```bash
curl localhost:5173/api/ping
# 期望：和上面 8089 返回同一份内容（说明 Vite 代理生效）
```

**三条全通再往下。** 任何一条不通，先回第一课修。

## 2. 本课要动的文件与创建顺序

**顺序不能乱**，后面的文件依赖前面的。按这个表从上往下做，中间不会报"找不到符号/找不到文件"。

| # | 文件 | 动作 | 前置（必须先有） | 验证方式 |
|---|---|---|---|---|
| 1 | `backend/pom.xml` | 改：加 4 个依赖 | 无 | `./mvnw -q -DskipTests compile` |
| 2 | `backend/src/main/resources/application.properties` | 改：数据源 + 上传大小 | 1 | 启动不报错 |
| 3 | `backend/src/main/resources/db/migration/V1__init_tracks.sql` | 新增 | 1（Flyway 依赖） | 启动后 `show tables` |
| 4 | `backend/src/main/java/io/tonika/track/Track.java` | 新增：实体 | 3（字段要跟表对应） | 编译通过 |
| 5 | `backend/src/main/java/io/tonika/track/TrackMapper.java` | 新增：Mapper | 4 | 编译通过 |
| 6 | `backend/src/main/java/io/tonika/track/TrackService.java` | 新增：业务逻辑 | 5 | 编译通过 |
| 7 | `backend/src/main/java/io/tonika/track/TrackController.java` | 新增：接口 | 6 | `curl` 能通 |
| 8 | `backend/src/main/java/io/tonika/web/GlobalExceptionHandler.java` | 新增：全局异常 | 无（只依赖 ApiResponse） | 传 `.txt` 有友好提示 |
| 9 | `backend/src/main/java/io/tonika/TonikaApplication.java` | 改：加 `@MapperScan` | 5 | 启动不报 mapper 缺失 |
| 10 | `frontend/src/api/client.js` | 改：加 upload/listTracks | 7（后端接口先跑通） | 页面能调 |
| 11 | `frontend/src/views/TracksView.vue` | 新增：页面 | 10 | — |
| 12 | `frontend/src/router/index.js` | 改：注册 `/tracks` | 11 | 能打开页面 |
| 13 | `frontend/src/App.vue` | 改：加导航 | 12 | 顶栏能跳 |

**两段式验证**：

```text
先做完 1–9，用 curl 验证后端 → 后端没问题，再做 10–13 前端
```

不要前后端一起改，否则报错分不清是哪边的问题。

---

## 3. 后端加四个依赖

`backend/pom.xml` 的 `<dependencies>` 里加：

```xml
<!-- ① MySQL 驱动：让 JVM 能连上 MySQL（运行时才需要，所以 scope=runtime） -->
<dependency>
    <groupId>com.mysql</groupId>
    <artifactId>mysql-connector-j</artifactId>
    <scope>runtime</scope>
</dependency>

<!-- ② ORM：MyBatis-Plus 的 Spring Boot 4 专用 starter -->
<!--    注意：普通的 mybatis-plus-boot-starter 只支持 SB2/3，用错会启动失败 -->
<dependency>
    <groupId>com.baomidou</groupId>
    <artifactId>mybatis-plus-spring-boot4-starter</artifactId>
    <version>3.5.19</version>
</dependency>

<!-- ③ 迁移工具：启动时自动执行 db/migration 下的 SQL，版本号自己涨 -->
<dependency>
    <groupId>org.flywaydb</groupId>
    <artifactId>flyway-core</artifactId>
</dependency>

<!-- ④ Flyway 的 MySQL 方言模块 -->
<!--    Flyway 10 开始把数据库支持拆出去了，不加这个启动会报 Unsupported Database: MySQL -->
<dependency>
    <groupId>org.flywaydb</groupId>
    <artifactId>flyway-mysql</artifactId>
</dependency>
```

| 依赖 | 作用 | 不写会怎样 |
|---|---|---|
| `mysql-connector-j` | 数据库驱动 | `No suitable driver` |
| `mybatis-plus-spring-boot4-starter` | 提供 `BaseMapper` 等 CRUD 能力 | 没有 ORM |
| `flyway-core` | 执行迁移脚本 | 表要手动建 |
| `flyway-mysql` | MySQL 方言 | `Unsupported Database: MySQL` |

**版本说明**：`flyway-*` 不写版本，由 Spring Boot 4.2 的 BOM 统一管理（当前 12.11.0）；`mybatis-plus` 必须写版本，而且必须用 `spring-boot4-starter`。

**验证**：

```bash
cd ~/myrepo/Tonika/backend
./mvnw -q -DskipTests compile     # 没输出 = 成功
```

---

## 4. 配置数据源与上传大小

`backend/src/main/resources/application.properties`：

```properties
# 应用名（日志里显示用）
spring.application.name=tonika

# 端口：你自己的环境是 8089
server.port=8089

# ========== 数据库 ==========
# jdbc:mysql://主机:端口/库名?参数
# serverTimezone 一定要写，不写时间会差 8 小时
# characterEncoding=utf8 保证中文不乱码
spring.datasource.url=jdbc:mysql://localhost:3306/tonika?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai

# Homebrew 装的 MySQL 默认用户是 root、密码为空
spring.datasource.username=root
spring.datasource.password=

# 驱动类名，MySQL 8 用 com.mysql.cj.jdbc.Driver
spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver

# ========== 上传大小 ==========
# 默认只有 1MB，一首歌随便就 5MB，必须放大
spring.servlet.multipart.max-file-size=20MB
spring.servlet.multipart.max-request-size=25MB

# ========== MyBatis-Plus ==========
# 把真正执行的 SQL 打到控制台，学习阶段非常有用：能看到 ORM 到底发了什么 SQL
mybatis-plus.configuration.log-impl=org.apache.ibatis.logging.stdout.StdOutImpl
```

**验证**：启动后端（`./mvnw spring-boot:run`），日志里不应出现 `Failed to configure a DataSource`。

> 如果启动直接失败，先确认 `mysql -u root -e "select 1;"` 能成功。

---

## 5. 用 Flyway 建表

新建文件：`backend/src/main/resources/db/migration/V1__init_tracks.sql`

```sql
-- Flyway 的命名规则：V<版本号>__<描述>.sql（两个下划线！）
-- 启动时按版本号从小到大执行，执行过的记录写进 flyway_schema_history 表
CREATE TABLE tracks (                                    -- 建表：表名叫 tracks
    id            BIGINT       NOT NULL AUTO_INCREMENT,  -- 列1：主键，自增
    title         VARCHAR(128) NOT NULL,                 -- 列2：标题，最长 128 个字符
    original_name VARCHAR(255) NOT NULL,                 -- 列3：用户上传时的原始文件名
    stored_name   VARCHAR(255) NOT NULL,                 -- 列4：服务器上的实际文件名（UUID）
    size_bytes    BIGINT       NOT NULL,                 -- 列5：文件大小，单位字节
    content_type  VARCHAR(64),                           -- 列6：audio/mpeg 之类，可以为空
    created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,  -- 列7：上传时间，默认当前时间
    PRIMARY KEY (id)                                     -- 表级约束：把 id 设为主键
) ENGINE = InnoDB                                        -- 存储引擎
  DEFAULT CHARSET = utf8mb4                              -- 字符集
  COLLATE = utf8mb4_unicode_ci;                          -- 排序/比较规则
```

### 5.1 一条建表语句的基本形状

```sql
CREATE TABLE 表名 (
    列名 类型 [约束],
    列名 类型 [约束],
    ...
    [表级约束]
);
```

四条硬规则（不遵守直接语法错误）：

| 规则 | 说明 |
|---|---|
| 以分号结尾 | `;` 是一条语句的结束 |
| 逗号分隔列定义 | 列与列之间 `,`，但**最后一个列定义后面不能有逗号** |
| 关键字不区分大小写 | `create table` 和 `CREATE TABLE` 等价，习惯写大写 |
| 注释写法 | `--` 后面**必须有一个空格**；或用 `/* ... */` |

### 5.2 逐块拆解

| 片段 | 含义 |
|---|---|
| `CREATE TABLE tracks (` | 建一张表，名字叫 `tracks`，括号里是列定义 |
| `id BIGINT NOT NULL AUTO_INCREMENT` | 列名 `id`、类型 `BIGINT`、约束：非空 + 自增 |
| `title VARCHAR(128) NOT NULL` | 列名 `title`、变长字符串最长 128 字符、非空 |
| `VARCHAR(255)` | 255 是**字符数**不是字节数；中文也算 1 个字符 |
| `size_bytes BIGINT` | 存字节数，一首 5MB 的歌 = 5242880，用 INT 也够，但 BIGINT 更保险 |
| `content_type VARCHAR(64)` | 没有 `NOT NULL`，所以这一列**可以为空** |
| `created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP` | 插入时不传这个列，数据库自动填当前时间 |
| `PRIMARY KEY (id)` | 表级约束：声明 `id` 是主键 |
| `)` 后面的 `ENGINE / CHARSET / COLLATE` | 表的属性，不属于列定义 |
| 末尾 `;` | 语句结束 |

### 5.3 类型怎么选

| 类型 | 含义 | 范围 / 注意 |
|---|---|---|
| `BIGINT` | 8 字节整数 | 约 ±9.2×10¹⁸，当主键永远够 |
| `INT` | 4 字节整数 | 约 ±21 亿；自增主键长期可能不够用 |
| `VARCHAR(n)` | 变长字符串，最多 n 个字符 | `n` 是字符数；utf8mb4 下一个字符最多占 4 字节 |
| `TIMESTAMP` | 日期 + 时间，**带时区转换** | 范围 1970–2038；读写时按会话时区换算 |
| `DATETIME` | 日期 + 时间，**不带时区** | 范围 1000–9999；存什么读什么 |

> 本表用 `TIMESTAMP` 是图方便（能写 `DEFAULT CURRENT_TIMESTAMP`）。
> 如果你在意 2038 年上限，换成 `DATETIME DEFAULT CURRENT_TIMESTAMP` 也行（MySQL 5.6+ 支持）。

### 5.4 约束

| 约束 | 含义 | 本表用在哪 |
|---|---|---|
| `NOT NULL` | 这一列不能为 `NULL` | 除 `content_type` 外都加了 |
| `DEFAULT 值` | 插入时不给这一列，就用这个默认值 | `created_at` 默认当前时间 |
| `AUTO_INCREMENT` | 自增，插入时不用给值（必须配合主键/唯一索引） | `id` |
| `PRIMARY KEY (id)` | 主键 = **唯一 + 非空 + 自动建索引** | 表末尾单独一行 |

> 主键写在列后面（`id BIGINT PRIMARY KEY`）和写在表末尾（`PRIMARY KEY (id)`）都合法，
> 后者在**复合主键**（多列一起当主键）时必须用。

### 5.5 表选项

| 选项 | 含义 |
|---|---|
| `ENGINE = InnoDB` | 存储引擎。支持事务、行级锁、外键；MySQL 8 的默认值 |
| `DEFAULT CHARSET = utf8mb4` | 字符集。**utf8mb4 才是完整的 UTF-8**（能存 emoji），老 `utf8` 只有 3 字节 |
| `COLLATE = utf8mb4_unicode_ci` | 排序/比较规则。`ci` = case insensitive，比较时不区分大小写 |

### 5.6 和 Java 实体怎么对应

| SQL 列 | Java 字段 | 类型对应 |
|---|---|---|
| `id BIGINT` | `Long id` | BIGINT → Long |
| `title VARCHAR(128)` | `String title` | VARCHAR → String |
| `original_name VARCHAR(255)` | `originalName` | 下划线 ↔ 驼峰**自动映射** |
| `stored_name` | `storedName` | 同上 |
| `size_bytes BIGINT` | `Long sizeBytes` | 同上 |
| `content_type` | `contentType` | 同上 |
| `created_at TIMESTAMP` | `LocalDateTime createdAt` | TIMESTAMP → LocalDateTime |

> 这张表就是 §6.1 里 `Track.java` 的字段来源。**SQL 改了，Java 必须跟着改**。

### 5.7 三个设计决定

| 设计 | 为什么 |
|---|---|
| `original_name` 和 `stored_name` 分开 | 原始名给用户看；存储名用 UUID，避免重名、中文、路径穿越 |
| `utf8mb4` | 中文、emoji 都能存；`utf8` 不够 |
| 文件名 `V1__init_tracks.sql` | 版本号 + 双下划线 + 描述，缺一不可 |

### 5.8 几个常用 SQL（学习阶段够用）

```sql
-- 看表结构（字段、类型、是否可空、默认值）
DESC tracks;

-- 看这张表实际是怎么建的（含引擎、字符集）
SHOW CREATE TABLE tracks;

-- 查最新 10 条
SELECT * FROM tracks ORDER BY id DESC LIMIT 10;

-- 手动插一条（id 自增，不用给）
INSERT INTO tracks (title, original_name, stored_name, size_bytes, content_type)
VALUES ('测试', 'a.mp3', 'uuid.mp3', 5242880, 'audio/mpeg');

-- 看插进去没有
SELECT id, title, size_bytes FROM tracks;
```

> `DESC` 是 `DESCRIBE` 的简写；`LIMIT 10` 只取前 10 行。

**验证**（重启后端后）：

```bash
mysql -u root tonika -e "show tables;"
# 应该看到：flyway_schema_history、tracks

mysql -u root tonika -e "desc tracks;"
```

> 以后改表**不要再手动改**，新建 `V2__add_duration.sql`，Flyway 会自动补跑。

---

## 6. 后端代码（5 个新文件 + 1 处修改）

先建包目录（从项目根开始算）：

```bash
mkdir -p backend/src/main/java/io/tonika/track
```

### 6.0 先看全景：一条上传请求穿过哪些文件

```text
浏览器（TracksView.vue）
  │ POST /api/tracks  （multipart）
  ▼
Vite 代理（5173 → 8089）
  ▼
TrackController        ← HTTP 入口：收参数、包响应
  ▼
TrackService           ← 业务：校验、存文件、组装实体
  ├─▶ 文件系统          storage/audio/<uuid>.mp3
  └─▶ TrackMapper       ← 数据访问：发 SQL
        ▼
      MySQL  tracks 表
  ▲
  │ 返回 Track 对象
TrackController → ApiResponse<Track> → 前端表格
```

**异常走另一条路**：任何一层 `throw`，都被 `GlobalExceptionHandler` 接住，转成 `ApiResponse.fail(...)`。

| 层 | 文件 | 一句话职责 |
|---|---|---|
| 入口 | `TrackController` | 接 HTTP、调 Service、包响应 |
| 业务 | `TrackService` | 校验、存文件、组装数据 |
| 数据 | `TrackMapper` | 只发 SQL |
| 模型 | `Track` | 一条记录的载体 |
| 横切 | `GlobalExceptionHandler` | 统一异常出口 |
| 装配 | `TonikaApplication` | 扫描 bean、注册 Mapper |

### 6.1 实体 `backend/src/main/java/io/tonika/track/Track.java`

> **角色**：数据模型（实体）。一个 `Track` 对象 = `tracks` 表的一行。
>
> **谁创建它**：`TrackService` 里 `new Track()`，填好字段后交给 `TrackMapper.insert()`。
>
> **谁用它**：
> - `TrackMapper` 读它的字段生成 `INSERT` / `SELECT` 的列；
> - `TrackController` 把它包进 `ApiResponse` 返回；
> - 前端 `TracksView.vue` 收到的是它的 JSON（`id`、`title`、`sizeBytes`…）。
>
> **它不做什么**：不写 SQL、不做校验、不碰 HTTP。只负责"装数据"。


> **前置**：§5 的表已建好，字段要和下面一一对应。

```java
package io.tonika.track;                       // 新建的包：和 web 包平级

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("tracks")                            // 告诉 MyBatis-Plus：这个类对应 tracks 表
public class Track {

    @TableId(type = IdType.AUTO)                // 主键，且是数据库自增
    private Long id;                            // 插入后 MP 会把自增 id 回填到这个字段

    private String title;                       // title        → title 列
    private String originalName;                // originalName → original_name（驼峰自动转下划线）
    private String storedName;                  // storedName   → stored_name
    private Long sizeBytes;                     // sizeBytes    → size_bytes
    private String contentType;                 // contentType  → content_type
    private LocalDateTime createdAt;            // createdAt    → created_at

    // 下面是普通 getter/setter。
    // 没用 Lombok：少一个依赖，也少一个"IEDA 要装插件"的坑。
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getOriginalName() { return originalName; }
    public void setOriginalName(String originalName) { this.originalName = originalName; }

    public String getStoredName() { return storedName; }
    public void setStoredName(String storedName) { this.storedName = storedName; }

    public Long getSizeBytes() { return sizeBytes; }
    public void setSizeBytes(Long sizeBytes) { this.sizeBytes = sizeBytes; }

    public String getContentType() { return contentType; }
    public void setContentType(String contentType) { this.contentType = contentType; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    // 【为什么写 toString】
    // 不写的话，System.out.println(track) 只会打印 "io.tonika.track.Track@1a2b3c"，
    // 写了才能看到每个字段的值，debug 时一眼就能确认数据对不对。
    @Override
    public String toString() {
        return "Track{id=" + id
                + ", title='" + title + "'"
                + ", originalName='" + originalName + "'"
                + ", storedName='" + storedName + "'"
                + ", sizeBytes=" + sizeBytes
                + ", contentType='" + contentType + "'"
                + ", createdAt=" + createdAt
                + "}";
    }
}
```

**为什么字段名和列名对得上**：MyBatis-Plus 默认开启 `map-underscore-to-camel-case`，
`originalName` 会自动映射 `original_name`，不用写 `@TableField`。

#### 逐行解释 Track.java

| 片段 | 含义 |
|---|---|
| `package io.tonika.track;` | 这个类在哪个包；包名要和目录层级一致 |
| `import java.time.LocalDateTime;` | 用到哪个类就 import 哪个 |
| `import com.baomidou...TableName;` 等 | MyBatis-Plus 的三个注解 |
| `@TableName("tracks")` | **类级注解**：告诉 MyBatis-Plus 这个类对应 `tracks` 表。不写的话默认用类名的小写（`track`），和表名对不上 |
| `public class Track {` | 普通 Java 类，没有父类 |
| `@TableId(type = IdType.AUTO)` | **字段级注解**：标在主键上。`IdType.AUTO` = 交给数据库自增，插入后 MP 会把生成的 id 回填到这个对象 |
| `private Long id;` | 为什么用 `Long` 不用 `long`：插入前它还是 `null`（表示"还没有 id"），基本类型 `long` 默认是 0，分不清"没 id"和"id 就是 0" |
| `private String title;` | 字段名 `title` → 列名 `title` |
| `private String originalName;` | 驼峰 `originalName` → 下划线 `original_name`（MP 默认开启的映射规则） |
| `private Long sizeBytes;` | `Long` 对应 SQL 的 `BIGINT` |
| `private LocalDateTime createdAt;` | 对应 SQL 的 `TIMESTAMP`；`java.time.LocalDateTime` 是 Java 8 的时间类型 |
| `public Long getId()` / `setId(...)` | **getter / setter**：MyBatis-Plus 靠它们读写字段，Jackson（序列化 JSON）也靠它们。少了任何一个，对应字段就不会出现在响应里 |
| `@Override public String toString()` | 覆盖 `Object` 的 toString；打印对象时显示字段值，而不是 `Track@1a2b3c` |

> 为什么不用 Lombok 的 `@Data`：少一个依赖，也少一个"IDEA 要装插件"的坑。
> 代价是这些 getter/setter 要自己写。

### 6.2 Mapper `backend/src/main/java/io/tonika/track/TrackMapper.java`

> **角色**：数据访问层（DAO）。唯一的职责是**跟数据库说话**。
>
> **谁调用它**：只有 `TrackService`（Controller 不会直接调它）。
>
> **它调用谁**：MyBatis-Plus 根据方法名 + 实体注解生成 SQL，打到 `tracks` 表。
>
> **它不做什么**：不写业务规则（比如"格式必须是 mp3"），那属于 Service。
>
> **为什么是空接口**：`BaseMapper<Track>` 已经提供了 `insert` / `selectList` / `deleteById` 等，
> 需要复杂 SQL 时再在这里加方法 + XML。


> **前置**：上一节（§6.1）的 `Track.java` 已存在。

```java
package io.tonika.track;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;

public interface TrackMapper extends BaseMapper<Track> {
    // 空接口就够了。
    // BaseMapper 已经提供：insert / selectById / selectList / updateById / deleteById ...
    // 以后要写复杂 SQL，再在这里加方法 + 对应的 XML。
}
```

#### 逐行解释 TrackMapper.java

| 片段 | 含义 |
|---|---|
| `public interface TrackMapper` | 是**接口**不是类。运行时 MyBatis-Plus 用动态代理生成实现类 |
| `extends BaseMapper<Track>` | 泛型参数 `Track` 告诉 MP："这个 Mapper 操作 Track 实体对应的表" |
| 方法体为空 | `insert` / `selectById` / `selectList` / `updateById` / `deleteById` 全部由 `BaseMapper` 提供 |
| `@MapperScan` 在哪 | 不在这里，在启动类上（§6.6）；没有它，这个接口不会被注册成 bean |

**常用方法（不用自己写）**：

| 方法 | 对应 SQL |
|---|---|
| `insert(track)` | `INSERT INTO tracks ...` |
| `selectById(1L)` | `SELECT ... WHERE id = 1` |
| `selectList(wrapper)` | `SELECT ... WHERE ...` |
| `updateById(track)` | `UPDATE ... WHERE id = ?` |
| `deleteById(1L)` | `DELETE ... WHERE id = 1` |

### 6.3 服务 `backend/src/main/java/io/tonika/track/TrackService.java`

> **角色**：业务层。**所有规则都在这里**：格式白名单、UUID 命名、目录创建、组装实体。
>
> **谁调用它**：只有 `TrackController`。
>
> **它调用谁**：
> - `TrackMapper`（写库、查库）
> - 文件系统（`Files.createDirectories`、`MultipartFile.transferTo`）
>
> **它不做什么**：不解析 HTTP 参数、不返回 `ApiResponse`（那是 Controller 的活）。
>
> **一句话**：Controller 只懂 HTTP，Mapper 只懂 SQL，Service 是中间那个"懂业务"的。


> **前置**：上一节（§6.2）的 `TrackMapper.java` 已存在。

```java
package io.tonika.track;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;

@Service                                        // 交给 Spring 管理，能注入 Mapper
public class TrackService {

    // 扩展名白名单：只放行音频，别的格式一律拒
    private static final Set<String> ALLOWED = Set.of("mp3", "wav", "ogg", "m4a", "flac");

    // 文件存哪：相对于 backend/ 的运行目录 → backend/storage/audio
    private final Path audioDir = Paths.get("storage", "audio");

    private final TrackMapper trackMapper;

    // 构造器注入：Spring 自动把 TrackMapper 传进来（不用 new）
    public TrackService(TrackMapper trackMapper) {
        this.trackMapper = trackMapper;
        // 【DEBUG】启动时打印一次：确认文件到底会存到哪个绝对路径
        System.out.println("[DEBUG] 音频目录 = " + audioDir.toAbsolutePath());
    }

    public Track save(MultipartFile file, String title) throws IOException {
        // 1) 基础校验
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("文件为空");
        }

        // 2) 取扩展名（原始文件名可能是 null，先兜底）
        String original = file.getOriginalFilename() == null ? "unknown" : file.getOriginalFilename();
        int dot = original.lastIndexOf('.');
        String ext = dot >= 0 ? original.substring(dot + 1).toLowerCase() : "";
        if (!ALLOWED.contains(ext)) {
            throw new IllegalArgumentException("不支持的格式：" + ext);
        }

        // 【DEBUG】看看到底收到了什么
        System.out.println("[DEBUG] 收到文件 original=" + original
                + ", ext=" + ext
                + ", size=" + file.getSize() + " 字节"
                + ", contentType=" + file.getContentType());

        // 3) 确保目录存在（第一次运行时还没有）
        Files.createDirectories(audioDir);

        // 4) 存储名用 UUID：避免重名、中文、以及 ../../ 这种路径穿越
        String storedName = UUID.randomUUID() + "." + ext;
        // toAbsolutePath() 很重要：传相对路径时 Spring 会相对临时目录解析
        Path targetPath = audioDir.resolve(storedName).toAbsolutePath();
        // 【DEBUG】文件到底落哪了？把这个路径复制到 Finder / 资源管理器里能看到
        System.out.println("[DEBUG] 落盘路径 = " + targetPath);
        file.transferTo(targetPath);

        // 5) 组装实体并写库
        Track track = new Track();
        track.setTitle(title == null || title.isBlank() ? original : title.trim());
        track.setOriginalName(original);
        track.setStoredName(storedName);
        track.setSizeBytes(file.getSize());
        track.setContentType(file.getContentType());
        track.setCreatedAt(LocalDateTime.now());
        trackMapper.insert(track);      // 执行 INSERT，成功后 id 会自动回填到 track
        // 【DEBUG】打印整个对象：因为 Track 有 toString()，这里能看到所有字段（含自增 id）
        System.out.println("[DEBUG] 入库成功 -> " + track);
        return track;
    }

    public List<Track> latest() {
        QueryWrapper<Track> q = new QueryWrapper<>();
        q.orderByDesc("id")             // 最新的在前
         .last("limit 50");             // 先写死 50 条；分页下一课再加
        List<Track> list = trackMapper.selectList(q);
        // 【DEBUG】查出来几条
        System.out.println("[DEBUG] 查询到 " + list.size() + " 条记录");
        return list;
    }
}
```

#### 逐行解释 TrackService.java

| 片段 | 含义 |
|---|---|
| `@Service` | 把这个类注册成 Spring bean，别的类才能注入它 |
| `private static final Set<String> ALLOWED` | `static` 属于类（不随对象创建）；`final` 引用不变；`Set.of(...)` 创建**不可变集合**，防止被误改 |
| `private final Path audioDir` | `final`：构造完就不能再指向别的路径；`Path`：NIO 的路径对象（比 String 更安全） |
| `Paths.get("storage", "audio")` | 拼路径，自动处理分隔符（Mac 用 `/`、Windows 用 `\`）。**相对的是 JVM 工作目录**，不是类文件位置 |
| `private final TrackMapper trackMapper` | 依赖声明成 `final`，强制必须在构造器里赋值 |
| `public TrackService(TrackMapper trackMapper)` | **构造器注入**：Spring 创建这个 bean 时，自动把 `TrackMapper` 传进来。不用 `@Autowired`（新版 Spring 单构造器可省略） |
| `MultipartFile file` | Spring 对"上传的文件"的抽象，能拿到文件名、大小、类型、内容 |
| `file.isEmpty()` | 文件是否为空（没选文件 / 0 字节） |
| `file.getOriginalFilename()` | 用户上传时的原始文件名，可能为 `null`，所以先兜底 |
| `original.lastIndexOf('.')` | 找最后一个 `.` 的位置，用来切扩展名 |
| `original.substring(dot + 1)` | 取 `.` 后面的部分 |
| `.toLowerCase()` | 统一小写，避免 `MP3` 和 `mp3` 被当成两种 |
| `ALLOWED.contains(ext)` | 在白名单里才算合法 |
| `Files.createDirectories(audioDir)` | 建目录；父目录不存在会一并创建；已存在不报错 |
| `UUID.randomUUID()` | 生成随机唯一字符串（如 `3f2a...-c1`），当存储名避免重名 |
| `audioDir.resolve(storedName)` | 在目录后面拼上文件名，得到完整路径 |
| `.toAbsolutePath()` | 转成绝对路径。**必须**：`transferTo` 传相对路径时，Spring 会相对临时目录解析 |
| `file.transferTo(targetPath)` | 把上传的内容写到磁盘 |
| `track.setXxx(...)` | 逐个字段填充实体 |
| `trackMapper.insert(track)` | 执行 `INSERT`；成功后 MP 把自增 id 回填到 `track.getId()` |
| `new QueryWrapper<Track>()` | 用 Java 代码拼 SQL 条件（不用手写 SQL 字符串） |
| `q.orderByDesc("id")` | 拼 `ORDER BY id DESC` |
| `q.last("limit 50")` | 在 SQL 末尾追加 `limit 50`（简单粗暴，分页要用 `Page`） |
| `trackMapper.selectList(q)` | 执行 `SELECT`，返回 `List<Track>` |

### 6.4 接口 `backend/src/main/java/io/tonika/track/TrackController.java`

> **角色**：接口层（HTTP 入口）。只做三件事：**接参数 → 调 Service → 包响应**。
>
> **谁调用它**：浏览器发 `POST /api/tracks`（经 Vite 代理）或 `curl` 直接打 8089。
>
> **它调用谁**：`TrackService.upload(...)` / `trackService.latest()`。
>
> **它不做什么**：不写业务判断、不直接操作数据库、不 new 实体。
>
> **URL 怎么拼**：类上 `@RequestMapping("/api/tracks")` + 方法上 `@PostMapping` = `POST /api/tracks`。


> **前置**：上一节（§6.3）的 `TrackService.java` 已存在。

```java
package io.tonika.track;

import java.io.IOException;
import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import io.tonika.web.ApiResponse;      // 跨包使用，必须 import（同一个包才不用）

@RestController
@RequestMapping("/api/tracks")        // 类级前缀：这个类所有接口都以 /api/tracks 开头
public class TrackController {

    private final TrackService trackService;

    public TrackController(TrackService trackService) {
        this.trackService = trackService;
    }

    // POST /api/tracks
    // 请求格式必须是 multipart/form-data，字段名 file 要和方法参数对齐
    @PostMapping
    public ApiResponse<Track> upload(
            @RequestParam("file") MultipartFile file,                          // 文件本体
            @RequestParam(value = "title", required = false) String title)     // 标题，可选
            throws IOException {
        // 【DEBUG】HTTP 层收到的参数（文件可能为 null，先判空再取名字）
        System.out.println("[DEBUG] POST /api/tracks title=" + title
                + ", file=" + (file == null ? "null" : file.getOriginalFilename())
                + ", size=" + (file == null ? 0 : file.getSize()));
        return ApiResponse.ok(trackService.save(file, title));
    }

    // GET /api/tracks
    @GetMapping
    public ApiResponse<List<Track>> list() {
        return ApiResponse.ok(trackService.latest());
    }
}
```

> `@RequestParam("file")` 的名字必须和前端 `FormData.append('file', ...)` 完全一致，
> 否则报 `Required part 'file' is not present`。

#### 这 5 行单独拆：扩展名是怎么取出来的

原文：

```java
String original = file.getOriginalFilename() == null ? "unknown" : file.getOriginalFilename();
int dot = original.lastIndexOf('.');
String ext = dot >= 0 ? original.substring(dot + 1).toLowerCase() : "";
if (!ALLOWED.contains(ext)) {
    throw new IllegalArgumentException("不支持的格式：" + ext);
}
```

**第 1 行：先拿到文件名，并处理 null**

```java
String original = file.getOriginalFilename() == null ? "unknown" : file.getOriginalFilename();
```

拆成三块：

| 片段 | 含义 |
|---|---|
| `file.getOriginalFilename()` | 返回用户上传时的文件名，类型是 `String`，**可能是 `null`**（某些客户端不带文件名） |
| `== null` | 判断引用是否为空。注意：它只判断 `null`，**不判断空字符串 `""`** |
| `A ? B : C` | 三元运算符：`A` 成立取 `B`，否则取 `C` |

上面这一行等价于：

```java
String name = file.getOriginalFilename();
String original;
if (name == null) {
    original = "unknown";
} else {
    original = name;
}
```

**为什么要判 null**：下一行 `original.lastIndexOf('.')` 如果 `original` 是 `null`，
直接抛 `NullPointerException`，整个上传 500。

> 这行的小毛病：`getOriginalFilename()` 调了两次。更严谨的写法是先存局部变量：
> ```java
> String name = file.getOriginalFilename();
> String original = (name == null || name.isBlank()) ? "unknown" : name;
> ```
> `isBlank()` 还能挡住 `"   "` 这种只有空格的假文件名。

---

**第 2 行：找最后一个点的位置**

```java
int dot = original.lastIndexOf('.');
```

| 片段 | 含义 |
|---|---|
| `original` | 上一步拿到的文件名，比如 `test.mp3` |
| `.lastIndexOf('.')` | 从左往右找，返回**最后一个** `.` 的下标（从 0 开始）；找不到返回 `-1` |
| `int dot` | 存这个下标 |

**为什么用 lastIndexOf 而不是 indexOf**：文件名里可能不止一个点。

| 文件名 | `indexOf('.')` | `lastIndexOf('.')` | 哪个对 |
|---|---|---|---|
| `test.mp3` | 4 | 4 | 一样 |
| `my.song.v2.mp3` | 2（错，切出来是 `song.v2.mp3`） | 10（对，切出来是 `mp3`） | 用 last |
| `noext` | -1 | -1 | 没有点，后面要处理 |

---

**第 3 行：从点后面截取，并转小写**

```java
String ext = dot >= 0 ? original.substring(dot + 1).toLowerCase() : "";
```

| 片段 | 含义 |
|---|---|
| `dot >= 0` | 找到了点（不是 -1） |
| `original.substring(dot + 1)` | 从点的**下一个字符**截到末尾。`test.mp3`（dot=4）→ `substring(5)` → `mp3` |
| `.toLowerCase()` | 全转小写，`MP3` → `mp3`，避免白名单里要写两遍 |
| `: ""` | 没有点就返回空字符串；空字符串不在白名单里，自然会被拒绝 |

**为什么 `+ 1`**：`dot` 指向 `.` 本身，扩展名从它后面一位开始。

---

**第 4–6 行：白名单校验**

```java
if (!ALLOWED.contains(ext)) {
    throw new IllegalArgumentException("不支持的格式：" + ext);
}
```

| 片段 | 含义 |
|---|---|
| `ALLOWED.contains(ext)` | `Set` 的查找，O(1)；`ALLOWED = Set.of("mp3","wav","ogg","m4a","flac")` |
| `!` | 取反：**不**在白名单里 |
| `throw new IllegalArgumentException("...")` | 主动抛异常，结束这次请求 |
| 谁来接这个异常 | `GlobalExceptionHandler`（§6.5）→ 转成 `{"code":400,"message":"不支持的格式：txt"}` |

**为什么要主动抛，而不是 `return null`**：抛异常能立刻中断流程，后面"落盘""写库"都不会执行；
返回 null 的话，调用方还得判断 null，容易漏。

---

**各种输入的结果**

| 上传的文件名 | `original` | `dot` | `ext` | 结果 |
|---|---|---|---|---|
| `test.mp3` | `test.mp3` | 4 | `mp3` | ✅ 通过 |
| `A.MP3` | `A.MP3` | 1 | `mp3` | ✅ 通过（被 toLowerCase） |
| `my.song.v2.wav` | `my.song.v2.wav` | 10 | `wav` | ✅ 通过 |
| `.mp3`（隐藏文件） | `.mp3` | 0 | `mp3` | ✅ 通过（边界，无害） |
| `test.tar.gz` | `test.tar.gz` | 8 | `gz` | ❌ 拒绝（只认最后一段） |
| `noext` | `noext` | -1 | `""` | ❌ 拒绝 |
| `test.` | `test.` | 4 | `""` | ❌ 拒绝 |
| `null` | `unknown` | -1 | `""` | ❌ 拒绝 |

---

#### 逐行解释 TrackController.java

| 片段 | 含义 |
|---|---|
| `@RestController` | = `@Controller` + `@ResponseBody`：方法的返回值直接写进响应体（JSON），不走模板 |
| `@RequestMapping("/api/tracks")` | **类级前缀**：这个类里所有接口的 URL 都以此开头 |
| `@PostMapping` | 对应 HTTP 的 `POST`（创建资源） |
| `@GetMapping` | 对应 HTTP 的 `GET`（读取资源） |
| `@RequestParam("file")` | 从请求里取名为 `file` 的参数；**名字必须和前端 `FormData.append('file', ...)` 一致** |
| `MultipartFile file` | 接收上传的文件；`POST` 用 `multipart/form-data` 时才有值 |
| `@RequestParam(value = "title", required = false)` | 取 `title`；`required = false` 表示可以不传 |
| `throws IOException` | 方法里可能发生 IO 异常（存文件），声明在签名上，交给上层处理 |
| `ApiResponse.ok(...)` | 把结果包成统一响应壳（`code=0`） |
| `ApiResponse<Track>` | 泛型：`data` 字段里装的是一个 `Track` |
| `ApiResponse<List<Track>>` | `data` 里装的是一个 `Track` 列表 |
| 构造器 | 注入 `TrackService`，Controller 自己不 new |

**URL 怎么拼**：

```text
类上 @RequestMapping("/api/tracks")  +  方法上 @PostMapping（无路径）
= POST /api/tracks
```

### 6.5 全局异常处理 `backend/src/main/java/io/tonika/web/GlobalExceptionHandler.java`

> **角色**：横切组件。**所有 Controller 抛出的异常，都在这里统一转成 `ApiResponse`**。
>
> **谁调用它**：没人显式调用——Spring 捕获到异常后自动路由到这里。
>
> **它调用谁**：`ApiResponse.fail(400, 消息)`。
>
> **影响范围**：整个应用的所有 `@RestController`，不是某一个接口专用。
>
> **为什么需要它**：没有它，`TrackService` 里 `throw new IllegalArgumentException("不支持的格式")`
> 会变成 500 + 一大段堆栈，前端只能显示"请求失败：HTTP 500"。


> **前置**：`ApiResponse` 已存在（第一课建的，路径 `backend/src/main/java/io/tonika/web/ApiResponse.java`）。

没有它，你传一个 `.txt` 会得到 500 + 一大段堆栈；有了它，返回统一格式的错误。

```java
package io.tonika.web;

import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@RestControllerAdvice          // 拦截所有 Controller 抛出的异常
public class GlobalExceptionHandler {

    // 我们自己 throw 的 IllegalArgumentException（比如格式不支持）
    @ExceptionHandler(IllegalArgumentException.class)
    public ApiResponse<Void> handleBadRequest(IllegalArgumentException e) {
        // 【DEBUG】把异常类型和消息打出来，方便定位是哪一步抛的
        System.out.println("[DEBUG] 业务异常: " + e.getClass().getSimpleName() + " - " + e.getMessage());
        return ApiResponse.fail(400, e.getMessage());
    }

    // Spring 自己抛的"文件太大"
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ApiResponse<Void> handleTooLarge(MaxUploadSizeExceededException e) {
        // 【DEBUG】文件超限时打印一下
        System.out.println("[DEBUG] 文件超过大小限制: " + e.getMessage());
        return ApiResponse.fail(413, "文件超过大小限制");
    }
}
```

**设计说明**：这里返回 HTTP 200 + `code=400`，而不是真正的 400 状态码。
因为前端的 `client.js` 约定"HTTP 非 2xx 就抛 `请求失败：HTTP xxx`"，会丢掉后端给的具体原因；
返回 200 + 业务码，前端就能显示"不支持的格式：txt"这种可读信息。

#### 逐行解释 GlobalExceptionHandler.java

| 片段 | 含义 |
|---|---|
| `@RestControllerAdvice` | **全局**异常处理器：作用于所有 `@RestController`，不需要在每个 Controller 里写 try-catch |
| `@ExceptionHandler(IllegalArgumentException.class)` | 指定"只处理这一种异常"；别的异常不受影响 |
| `public ApiResponse<Void> handleBadRequest(...)` | 返回统一壳；`Void` 表示 `data` 是 `null` |
| `ApiResponse.fail(400, e.getMessage())` | `code=400` + 异常消息。前端 `client.js` 看到 `code !== 0` 就会抛出这条消息 |
| `MaxUploadSizeExceededException` | Spring 在超过 `spring.servlet.multipart.max-file-size` 时抛的异常 |
| `e.getMessage()` | 异常的说明文字，比如 `不支持的格式：txt` |

> **为什么返回 HTTP 200 + `code=400`**：前端约定"HTTP 非 2xx 就抛 `请求失败：HTTP xxx`"，
> 那样会丢掉后端给的具体原因。返回 200 + 业务码，前端能显示人话。

### 6.6 改启动类 `backend/src/main/java/io/tonika/TonikaApplication.java`

> **角色**：应用入口 + 装配。它决定"哪些类会被 Spring 管理"。
>
> **谁调用它**：JVM 执行 `main()` 时调用。
>
> **它影响谁**：
> - `@SpringBootApplication` 扫描 `io.tonika` 及其子包 → 找到 `TrackController`、`TrackService`、`GlobalExceptionHandler`；
> - `@MapperScan("io.tonika.track")` → 把 `TrackMapper` 接口注册成可注入的 bean。
>
> **它不做什么**：不写业务、不写接口。只负责"把东西装配起来"。
>
> 不加 `@MapperScan` 的后果：`TrackService` 构造器要注入 `TrackMapper`，Spring 找不到 → 启动失败。


`backend/src/main/java/io/tonika/TonikaApplication.java`：

```java
package io.tonika;

import org.mybatis.spring.annotation.MapperScan;      // ← 新增 import
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@MapperScan("io.tonika.track")                        // ← 新增：扫描这个包下的 Mapper 接口
public class TonikaApplication {

    public static void main(String[] args) {
        SpringApplication.run(TonikaApplication.class, args);
    }
}
```

不加会报：
`Field trackMapper in ... required a bean of type 'io.tonika.track.TrackMapper' that could not be found`。

#### 逐行解释 TonikaApplication.java

| 片段 | 含义 |
|---|---|
| `@SpringBootApplication` | 三合一注解：`@Configuration`（配置类）+ `@EnableAutoConfiguration`（自动装配）+ `@ComponentScan`（扫描当前包及子包） |
| 扫描范围 | 因为类在 `io.tonika`，所以 `io.tonika.*` 下的 `@RestController`、`@Service`、`@RestControllerAdvice` 都会被找到 |
| `@MapperScan("io.tonika.track")` | MyBatis-Plus 专用：把这个包下的**接口**注册成 Mapper bean。没有它，`TrackService` 注入 `TrackMapper` 时 Spring 会说找不到 |
| `SpringApplication.run(TonikaApplication.class, args)` | 启动 Spring 容器：建 bean、起 Tomcat、连数据库、跑 Flyway |
| `main(String[] args)` | Java 程序入口，JVM 从这里开始执行 |

**启动顺序（大致）**：

```text
main() → 创建容器 → 扫描 bean → 读 application.properties → 连数据库
      → Flyway 执行迁移 → 启动 Tomcat → 注册 Mapper → 就绪
```

### 6.7 后端验证（必须先过这一关）

```bash
cd ~/myrepo/Tonika/backend
./mvnw spring-boot:run
```

另开终端：

```bash
# ① 上传（换成你本地真实的 mp3 路径）
curl -F "file=@/Users/simon/Music/test.mp3" -F "title=测试歌" localhost:8089/api/tracks
# 期望：{"code":0,"message":"ok","data":{"id":1,"title":"测试歌",...}}

# ② 列表
curl localhost:8089/api/tracks

# ③ 文件真的落盘了吗
ls -l storage/audio/

# ④ 错误分支：传个 txt，应返回 code=400
echo hi > /tmp/x.txt
curl -F "file=@/tmp/x.txt" localhost:8089/api/tracks
# 期望：{"code":400,"message":"不支持的格式：txt","data":null}
```

控制台里应该能看到 MyBatis-Plus 打印的 `==>  Preparing: INSERT INTO tracks ...`。

### 这些 `[DEBUG]` 打印长什么样

按本课代码，一次成功上传会依次打出（后端终端，不是浏览器控制台）：

```text
[DEBUG] 音频目录 = /Users/simon/myrepo/Tonika/backend/storage/audio
[DEBUG] POST /api/tracks title=测试歌, file=test.mp3, size=5242880
[DEBUG] 收到文件 original=test.mp3, ext=mp3, size=5242880 字节, contentType=audio/mpeg
[DEBUG] 落盘路径 = /Users/simon/myrepo/Tonika/backend/storage/audio/3f2a...c1.mp3
[DEBUG] 入库成功 -> Track{id=1, title='测试歌', originalName='test.mp3', storedName='3f2a...c1.mp3', sizeBytes=5242880, contentType='audio/mpeg', createdAt=2026-12-07T11:30:00}
==>  Preparing: INSERT INTO tracks ( title, original_name, ... ) VALUES ( ?, ?, ... )
==> Parameters: 测试歌(String), test.mp3(String), ...
<==    Updates: 1
```

查列表时：

```text
[DEBUG] 查询到 1 条记录
==>  Preparing: SELECT id,title,... FROM tracks ORDER BY id DESC limit 50
<==      Total: 1
```

传错误的文件时：

```text
[DEBUG] 收到文件 original=x.txt, ext=txt, size=3 字节, contentType=text/plain
[DEBUG] 业务异常: IllegalArgumentException - 不支持的格式：txt
```

**每条打印对应哪一步**：

| 打印 | 说明问题出在哪 |
|---|---|
| 没有"音频目录"这行 | Service 没被创建（检查 `@Service`、包扫描） |
| 没有"POST /api/tracks"这行 | 请求没进 Controller（检查 URL、代理） |
| 有"收到文件"但没有"落盘路径" | 在扩展名校验那一步就被拒了 |
| 有"落盘路径"但没有"入库成功" | 写数据库失败（看后面 MyBatis 的报错） |
| 有"入库成功"但 id 是 null | 主键没配 `@TableId(type = IdType.AUTO)` |

> **这些 `System.out.println` 是学习用的**。上线前删掉，或换成 SLF4J：
> `private static final Logger log = LoggerFactory.getLogger(TrackService.class);` 然后 `log.debug(...)`。
> 原因：`System.out` 并发时会互相穿插，也没法按级别开关。

---

## 7. 前端（1 个新文件 + 3 处修改）

> 路径同样从项目根 `~/myrepo/Tonika/` 算起。

### 7.1 扩展 `frontend/src/api/client.js`

> **前置**：后端 `POST /api/tracks`、`GET /api/tracks` 已经用 curl 验证通过。

原文件里的 `request()` 会强行加 `Content-Type: application/json`，**上传不能用它**——
浏览器要自己生成 `multipart/form-data; boundary=...`。所以把响应处理抽出来复用：

```js
import { config } from '@/config'

// 统一的响应处理：两道关卡，只返回 data
async function handle(res) {
  if (!res.ok) {                              // 第 1 关：HTTP 状态码不是 2xx
    throw new Error(`请求失败：HTTP ${res.status}`)
  }
  const body = await res.json()               // 把响应体解析成对象
  if (body.code !== 0) {                      // 第 2 关：后端业务码不是 0
    throw new Error(body.message || '业务错误')
  }
  return body.data                            // 页面只关心 data
}

// JSON 请求（GET / 普通 POST 都用它）
async function request(path, init) {
  const res = await fetch(`${config.apiBase}${path}`, {
    ...init,                                  // 把调用方传的 method/body 铺开
    headers: {
      'Content-Type': 'application/json',     // 默认声明：请求体是 JSON
      ...(init?.headers ?? {}),               // 调用方传了 headers 就合并
    },
  })
  return handle(res)
}

// 文件上传：body 是 FormData
// 绝对不要在这里设 Content-Type —— 浏览器会自动补 boundary
async function upload(path, formData) {
  const res = await fetch(`${config.apiBase}${path}`, {
    method: 'POST',
    body: formData,
  })
  return handle(res)
}

export const api = {
  ping: () => request('/ping'),               // 第一课就有
  listTracks: () => request('/tracks'),       // GET  /api/tracks
  uploadTrack: (formData) => upload('/tracks', formData),  // POST /api/tracks
}
```

#### 逐行解释 client.js

| 片段 | 含义 |
|---|---|
| `import { config } from '@/config'` | `@` 是 `src` 的别名（`vite.config.js` 里配的） |
| `async function handle(res)` | 异步函数；`res` 是 `fetch` 返回的 Response 对象 |
| `res.ok` | 布尔值：HTTP 状态码是否在 200–299 |
| `await res.json()` | 读响应体并解析成 JS 对象 |
| `body.code !== 0` | 后端约定的业务码：0 成功，非 0 失败 |
| `throw new Error(...)` | 抛出错误；调用方用 `try/catch` 接 |
| `async function request(path, init)` | `path` 必填；`init` 可选（method / body / headers） |
| `` fetch(`${config.apiBase}${path}`, {...}) `` | 拼成 `/api/xxx` 后发请求 |
| `...init` | 展开运算符：把调用方传的 method、body 铺进来 |
| `'Content-Type': 'application/json'` | 声明请求体是 JSON |
| `...(init?.headers ?? {})` | `?.` 可选链：`init` 为空就停下；`??` 空值合并：取不到用 `{}` |
| `async function upload(path, formData)` | 上传专用；**不设 Content-Type**，让浏览器自己生成 boundary |
| `export const api = { ... }` | 导出一个对象，页面通过 `api.xxx()` 调用 |
| `ping: () => request('/ping')` | 箭头函数：不带参数，直接转调 `request` |

### 7.2 新建 `frontend/src/views/TracksView.vue`

> **前置**：`frontend/src/api/client.js` 里已经有 `api.listTracks` / `api.uploadTrack`（§7.1）。

```vue
<script setup>
import { onMounted, ref } from 'vue'

import { api } from '@/api/client'

const tracks = ref([])      // 列表数据（数组）
const title = ref('')       // 用户填的标题，空着就用文件名
const file = ref(null)      // 选中的文件对象
const busy = ref(false)     // 上传中，用来禁用按钮
const error = ref('')       // 错误提示

// 拉列表
async function load() {
  try {
    tracks.value = await api.listTracks()
  } catch (e) {
    error.value = e.message
  }
}

// 选文件（原生 input 的 change 事件）
function onFileChange(event) {
  file.value = event.target.files?.[0] ?? null
}

// 点上传
async function submit() {
  if (!file.value) {
    error.value = '请先选择文件'
    return
  }
  busy.value = true
  error.value = ''
  try {
    // FormData 就是 multipart 请求体；字段名必须和后端 @RequestParam 对齐
    const fd = new FormData()
    fd.append('file', file.value)          // 对应后端 @RequestParam("file")
    if (title.value) {
      fd.append('title', title.value)      // 对应后端 @RequestParam("title")
    }

    await api.uploadTrack(fd)
    file.value = null
    title.value = ''
    await load()                           // 上传成功 → 刷新列表
  } catch (e) {
    error.value = e.message
  } finally {
    busy.value = false                     // 不管成功失败都要恢复按钮
  }
}

// 把字节数显示成 MB
function sizeText(bytes) {
  return (bytes / 1024 / 1024).toFixed(2) + ' MB'
}

// 进入页面就拉一次
onMounted(load)
</script>

<template>
  <h1 class="title">我的曲库</h1>

  <section class="card">
    <h2>上传音频</h2>
    <div class="row">
      <!-- v-model：输入框和 title 双向绑定 -->
      <input type="text" v-model="title" placeholder="标题（可选，默认用文件名）" />
      <!-- 原生文件选择控件 -->
      <input type="file" accept="audio/*" @change="onFileChange" />
      <button class="btn" :disabled="busy" @click="submit">
        {{ busy ? '上传中…' : '上传' }}
      </button>
    </div>
    <p v-if="error" class="err">{{ error }}</p>
  </section>

  <section class="card">
    <h2>曲库（最近 50 条）</h2>
    <!-- v-if：有数据才渲染表格 -->
    <table v-if="tracks.length" class="table">
      <thead>
        <tr>
          <th>#</th>
          <th>标题</th>
          <th>原始文件名</th>
          <th>大小</th>
          <th>上传时间</th>
        </tr>
      </thead>
      <tbody>
        <!-- v-for + :key：列表渲染，key 用唯一 id -->
        <tr v-for="t in tracks" :key="t.id">
          <td>{{ t.id }}</td>
          <td>{{ t.title }}</td>
          <td>{{ t.originalName }}</td>
          <td>{{ sizeText(t.sizeBytes) }}</td>
          <td>{{ t.createdAt }}</td>
        </tr>
      </tbody>
    </table>
    <p v-else class="hint">还没有记录，先上传一个。</p>
  </section>
</template>

<style scoped>
.title { margin: 0 0 16px; font-size: 24px; }
.card { border: 1px solid var(--line); border-radius: 10px; background: #fff; padding: 20px 22px; margin-bottom: 18px; }
.card h2 { margin: 0 0 12px; font-size: 16px; }
.row { display: flex; gap: 10px; align-items: center; flex-wrap: wrap; }
.row input[type='text'] { border: 1px solid var(--line); border-radius: 6px; padding: 8px 10px; min-width: 220px; }
.btn { border: 1px solid var(--accent); background: var(--accent); color: #fff; border-radius: 6px; padding: 8px 16px; cursor: pointer; }
.btn:disabled { opacity: 0.6; cursor: default; }
.table { width: 100%; border-collapse: collapse; font-size: 14px; }
.table th, .table td { border-bottom: 1px solid var(--line); padding: 8px 6px; text-align: left; }
.hint { color: var(--muted); font-size: 13px; }
.err { color: #b42318; font-size: 13px; margin: 10px 0 0; }
</style>
```

#### 逐行解释 TracksView.vue

**`<script setup>` 部分**

| 片段 | 含义 |
|---|---|
| `const tracks = ref([])` | 响应式数组：变了页面自动更新 |
| `const file = ref(null)` | 选中的文件对象；还没选时是 `null` |
| `const busy = ref(false)` | 上传中标记，用来禁用按钮 |
| `async function load()` | 拉列表 |
| `tracks.value = await api.listTracks()` | 请求结果赋值；**JS 里必须 `.value`** |
| `onMounted(load)` | 组件挂载完成后执行一次 `load()` |
| `event.target.files?.[0] ?? null` | `files` 可能为空，`?.` 防止报错；`??` 兜底成 `null` |
| `new FormData()` | 构造 multipart 请求体 |
| `fd.append('file', file.value)` | 追加字段；名字必须和后端 `@RequestParam("file")` 一致 |
| `if (title.value)` | 标题非空才追加，避免传空字符串 |
| `await api.uploadTrack(fd)` | 上传 |
| `await load()` | 上传成功后刷新列表 |
| `catch (e) { error.value = e.message }` | 失败时把错误信息显示到页面 |
| `finally { busy.value = false }` | 不管成功失败都要恢复按钮 |
| `sizeText(bytes)` | 把字节数格式化成 MB |

**`<template>` 部分**

| 片段 | 含义 |
|---|---|
| `v-model="title"` | 双向绑定：输入框和 `title` 互相同步 |
| `@change="onFileChange"` | 选文件后触发 |
| `:disabled="busy"` | 属性绑定；`busy` 为真时按钮禁用 |
| `@click="submit"` | 点击触发上传 |
| `v-if="error"` | 有错误才渲染这一行 |
| `v-if="tracks.length"` | 有数据才渲染表格 |
| `v-for="t in tracks" :key="t.id"` | 循环渲染；`:key` 给每行唯一标识，Vue 靠它高效更新 |
| `{{ t.title }}` | 插值：把值渲染成文本 |
| `v-else` | 与上面的 `v-if` 配对 |
| `sizeText(t.sizeBytes)` | 模板里也能调函数 |

### 7.3 注册路由 `frontend/src/router/index.js`

> **前置**：`frontend/src/views/TracksView.vue` 已存在（§7.2），否则 Vite 报 `Failed to resolve import`。

```js
import { createRouter, createWebHistory } from 'vue-router'
import { h } from 'vue'

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    {
      path: '/',
      name: 'home',
      component: () => import('@/views/HomeView.vue'),   // 懒加载：访问时才下载
    },
    {
      path: '/tracks',                                    // ← 新增
      name: 'tracks',
      component: () => import('@/views/TracksView.vue'),
    },
    {
      path: '/about',
      name: 'about',
      component: { render: () => h('div', 'About Page') }, // 内联组件，只能用 render，不能用字符串模板
    },
  ],
})

export default router
```

#### 逐行解释 router/index.js

| 片段 | 含义 |
|---|---|
| `createRouter({ ... })` | 创建路由实例 |
| `history: createWebHistory(...)` | History 模式：URL 里没有 `#` |
| `import.meta.env.BASE_URL` | 基础路径，Vite 注入；部署到子目录时用得上 |
| `routes: [ ... ]` | 路由表：一个对象 = 一条规则 |
| `path: '/'` | 浏览器地址栏里的路径 |
| `name: 'home'` | 路由名，可用于 `router.push({ name: 'home' })` |
| `component: () => import('@/views/HomeView.vue')` | **懒加载**：访问这个路径时才下载对应代码 |
| `component: Xxx`（直接引用） | 立即加载：进入应用就下载 |
| `export default router` | 导出给 `main.js` 用 |

**懒加载和直接引入的区别**：

| 写法 | 打包结果 | 适合 |
|---|---|---|
| `component: HomeView` | 打进主 bundle | 首页、布局 |
| `component: () => import(...)` | 单独切一个文件 | 其它页面 |

### 7.4 顶栏加导航 `frontend/src/App.vue`

> **前置**：路由里已经有 `/tracks`。

```vue
<script setup>
import { RouterLink, RouterView } from 'vue-router'   // ← 多引入 RouterLink
</script>

<template>
  <header class="topbar">
    <strong class="brand">Tonika</strong>
    <span class="sub">拆曲 · 阶段一骨架</span>

    <nav class="nav">
      <!-- RouterLink 会渲染成 <a>，当前路由自动加 router-link-active 类 -->
      <RouterLink to="/">首页</RouterLink>
      <RouterLink to="/tracks">曲库</RouterLink>
    </nav>
  </header>

  <main class="page">
    <RouterView />
  </main>
</template>

<style>
/* 原有样式保留，新增下面三条 */
.nav { margin-left: auto; display: flex; gap: 14px; }
.nav a { color: var(--muted); text-decoration: none; font-size: 14px; }
.nav a.router-link-active { color: var(--accent); }
</style>
```

#### 逐行解释 App.vue

| 片段 | 含义 |
|---|---|
| `import { RouterLink, RouterView } from 'vue-router'` | `RouterView` 是出口，`RouterLink` 是导航链接 |
| `<RouterLink to="/">首页</RouterLink>` | 会渲染成 `<a href="/">首页</a>`，点击时由路由接管，不刷新页面 |
| `to="/tracks"` | 目标路径，必须和 `router/index.js` 里的 `path` 一致 |
| `<RouterView />` | 占位：当前 URL 匹配到的组件渲染在这里 |
| `.nav a.router-link-active` | 当前路由对应的链接会自动加这个类，用来高亮 |
| `margin-left: auto` | 把导航推到右边（flex 布局的小技巧） |

### 7.5 前端验证

打开 <http://localhost:5173/tracks>：

1. 选一个 mp3，填标题，点上传
2. 表格出现记录
3. 刷新页面，记录还在（说明进了数据库，不是内存）
4. 后端终端能看到 `INSERT INTO tracks`

---

### 7.6 做完这一课，项目长这样

以 `~/myrepo/Tonika/` 为根：

```text
Tonika/
├── backend/
│   ├── pom.xml                                  ← §3 改（加 4 个依赖）
│   └── src/main/
│       ├── java/io/tonika/
│       │   ├── TonikaApplication.java           ← §6.6 改（加 @MapperScan）
│       │   ├── track/                           ← §6 新建的包
│       │   │   ├── Track.java                   ← §6.1
│       │   │   ├── TrackMapper.java             ← §6.2
│       │   │   ├── TrackService.java            ← §6.3
│       │   │   └── TrackController.java         ← §6.4
│       │   └── web/
│       │       ├── ApiResponse.java             ← 第一课
│       │       ├── PingController.java          ← 第一课
│       │       └── GlobalExceptionHandler.java  ← §6.5
│       └── resources/
│           ├── application.properties           ← §4 改
│           └── db/migration/V1__init_tracks.sql ← §5 新建
└── frontend/
    └── src/
        ├── api/client.js                        ← §7.1 改
        ├── router/index.js                      ← §7.3 改
        ├── views/HomeView.vue                   ← 第一课
        ├── views/TracksView.vue                 ← §7.2 新建
        └── App.vue                              ← §7.4 改
```

对着这张图和你的磁盘比一遍：**少一个文件就跑不通，多一个文件说明你走岔了**。

---

## 8. 验收清单

- [ ] `mysql -u root tonika -e "show tables;"` 有 `tracks` 和 `flyway_schema_history`
- [ ] `curl -F "file=@xx.mp3" localhost:8089/api/tracks` 返回 `code:0` 和自增 `id`
- [ ] `backend/storage/audio/` 下出现 UUID 命名的文件
- [ ] `curl localhost:8089/api/tracks` 能列出记录
- [ ] 传 `.txt` 返回 `code:400` + "不支持的格式：txt"
- [ ] 页面 `/tracks` 上传后表格有记录
- [ ] 刷新页面记录还在
- [ ] 顶栏"曲库"能跳转

---

## 9. 常见问题

| 现象 | 原因 | 处理 |
|---|---|---|
| 启动报 `Unsupported Database: MySQL` | 少了 `flyway-mysql` | 补依赖 |
| 启动报 `required a bean of type TrackMapper` | 没加 `@MapperScan` | 启动类加 `@MapperScan("io.tonika.track")` |
| `Required part 'file' is not present` | 前端字段名不是 `file` | `FormData.append('file', ...)` 对齐 |
| 上传 413 | 超过默认 1MB | 配 `spring.servlet.multipart.*` |
| 上传返回 415 / 解析失败 | 前端手动设了 `Content-Type` | 上传不要设，交给浏览器 |
| 列表时间是 8 小时前后 | 时区参数缺失 | URL 加 `serverTimezone=Asia/Shanghai` |
| 中文标题乱码 | 表或连接不是 utf8mb4 | 建表 `utf8mb4` + URL `characterEncoding=utf8` |
| Flyway 报 checksum 不匹配 | 改了已执行过的 `V1` | 别改历史脚本，新建 `V2__xxx.sql` |
| 8089 被占 | 上个后端没退 | `lsof -ti:8089 \| xargs kill` |
| 页面 404 `/tracks` | 路由没注册 | 检查 `router/index.js` |

---

## 10. 下一课预告

第三课开始碰音频本体：

- 浏览器 `decodeAudioData` 解码
- Web Worker 里跑 Essentia.js 算 chroma
- 页面画波形 + chroma 热力图
- 后端只收特征，不处理音频（对应 PLAN 的 P2）

> 本课的边界很清楚：**文件能传、能存、能列。**
> 音频"听得懂"是第三课的事，别提前把 chroma 塞进 `TrackService`——两件事的失败原因完全不同。
