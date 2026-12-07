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
<!-- ① MySQL 驱动：让 JVM 能跟 MySQL 通信 -->
<dependency>
    <!-- groupId：组织名，MySQL 官方是 com.mysql -->
    <groupId>com.mysql</groupId>
    <!-- artifactId：具体包名。MySQL 8 之后叫 mysql-connector-j；
         旧的 mysql-connector-java 已停止更新，别用 -->
    <artifactId>mysql-connector-j</artifactId>
    <!-- scope=runtime：编译时用不到它，只有运行时 JDBC 加载驱动才需要；
         写了它就不会被打进编译期依赖 -->
    <scope>runtime</scope>
</dependency>

<!-- ② ORM：MyBatis-Plus 的 Spring Boot 4 专用 starter -->
<dependency>
    <groupId>com.baomidou</groupId>
    <!-- 注意 artifactId：必须是 spring-boot4-starter；
         普通的 mybatis-plus-boot-starter 只兼容 Spring Boot 2/3，用错会启动失败 -->
    <artifactId>mybatis-plus-spring-boot4-starter</artifactId>
    <!-- MP 不在 Spring Boot 的 BOM 里，所以版本必须自己写 -->
    <version>3.5.19</version>
</dependency>

<!-- ③ 迁移工具：启动时按版本顺序执行 src/main/resources/db/migration 下的 SQL -->
<dependency>
    <groupId>org.flywaydb</groupId>
    <!-- 核心包；版本由 Spring Boot 4.2 的 BOM 管理（当前 12.11.0），不用写 -->
    <artifactId>flyway-core</artifactId>
</dependency>

<!-- ④ Flyway 的 MySQL 方言模块 -->
<dependency>
    <groupId>org.flywaydb</groupId>
    <!-- Flyway 10 起把各数据库的支持拆成独立模块，
         不加这个启动时会报 Unsupported Database: MySQL -->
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
# 应用名：日志和部分组件会显示它
spring.application.name=tonika

# 后端端口。你自己的环境改成了 8089，前端 vite.config.js 的 proxy.target 要和它一致
server.port=8089

# ==================== 数据库连接 ====================
# JDBC URL 的格式：jdbc:mysql://主机:端口/库名?参数1&参数2
#   localhost    MySQL 所在机器（本机）
#   3306         MySQL 端口（不是后端端口 8089）
#   tonika       库名
#   useUnicode=true&characterEncoding=utf8  中文不乱码
#   serverTimezone=Asia/Shanghai            时区，不写时间会差 8 小时
spring.datasource.url=jdbc:mysql://localhost:3306/tonika?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai

# 用户名。Homebrew 安装的 MySQL 默认是 root
spring.datasource.username=root

# 密码。Homebrew 默认没有密码，所以留空（不是写 "null"）
spring.datasource.password=

# 驱动类名。MySQL 8 用 com.mysql.cj.jdbc.Driver（旧版是 com.mysql.jdbc.Driver）
spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver

# ==================== 上传大小 ====================
# 单个文件上限。默认只有 1MB，一首歌随便就 5MB，必须放大
spring.servlet.multipart.max-file-size=20MB

# 整个请求上限（含表单其它字段），一般比单文件稍大
spring.servlet.multipart.max-request-size=25MB

# ==================== MyBatis-Plus ====================
# 把真正执行的 SQL 打到控制台。学习阶段非常有用：能看到 MP 到底发了什么 SQL
# 上线前建议删掉或改成日志级别控制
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
CREATE TABLE 表名 (          -- CREATE TABLE：建表；括号内是列定义
    列名 类型 [约束],         -- 一列：名字 + 类型 + 可选约束；逗号分隔
    列名 类型 [约束],         -- 下一列，同上
    ...                       -- 可以有很多列
    [表级约束]                -- 如 PRIMARY KEY (id)，写在所有列之后
);                            -- 括号闭合 + 分号结束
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
// 包声明：必须和文件所在目录 io/tonika/track 对应
package io.tonika.track;

// 上传时间用 LocalDateTime（Java 8 时间类），对应 SQL 的 TIMESTAMP
import java.time.LocalDateTime;

// 下面三个是 MyBatis-Plus 的注解，用来告诉 ORM 这个类怎么映射到表
import com.baomidou.mybatisplus.annotation.IdType;      // 主键策略：AUTO 自增 / INPUT 手填 / ASSIGN_ID 雪花
import com.baomidou.mybatisplus.annotation.TableId;     // 标在"主键字段"上
import com.baomidou.mybatisplus.annotation.TableName;   // 标在"类"上，指定表名

// 类级注解：这个类 ↔ tracks 表
// 不写的话 MP 默认用类名首字母小写当表名（Track → track），和实际表名 tracks 对不上
@TableName("tracks")
public class Track {                    // 一个 Track 对象 = tracks 表的一行记录

    // 主键字段。@TableId 说明"这是主键"
    // type = IdType.AUTO 表示"主键值由数据库自增生成"，插入时不用给
    @TableId(type = IdType.AUTO)
    private Long id;                    // 用 Long 不用 long：插入前是 null，表示"还没有 id"

    // 下面 6 个字段和表列一一对应。
    // Java 驼峰 ↔ 数据库下划线（originalName ↔ original_name），
    // MP 默认开启 map-underscore-to-camel-case，会自动转换，不用写 @TableField
    private String title;               // 标题        → title
    private String originalName;        // 原始文件名  → original_name
    private String storedName;          // 存储文件名  → stored_name
    private Long sizeBytes;             // 大小(字节)  → size_bytes
    private String contentType;         // MIME 类型   → content_type
    private LocalDateTime createdAt;    // 上传时间    → created_at

    // 以下每个 getter/setter 对应上面一个字段。
    // 为什么需要：MP 反射读写字段靠它们；Spring 序列化 JSON 也靠它们。
    // 少了某个 setter，查询出来的那一列就会是 null。
    public Long getId() { return id; }                          // 读主键 id
    public void setId(Long id) { this.id = id; }                // 写主键 id（MP 回填自增 id 时调用）
    public String getTitle() { return title; }                  // 读标题
    public void setTitle(String title) { this.title = title; }  // 写标题
    public String getOriginalName() { return originalName; }    // 读原始文件名
    public void setOriginalName(String originalName) { this.originalName = originalName; }  // 写原始文件名
    public String getStoredName() { return storedName; }        // 读存储文件名
    public void setStoredName(String storedName) { this.storedName = storedName; }          // 写存储文件名
    public Long getSizeBytes() { return sizeBytes; }            // 读大小
    public void setSizeBytes(Long sizeBytes) { this.sizeBytes = sizeBytes; }                // 写大小
    public String getContentType() { return contentType; }      // 读 MIME 类型
    public void setContentType(String contentType) { this.contentType = contentType; }      // 写 MIME 类型
    public LocalDateTime getCreatedAt() { return createdAt; }   // 读上传时间
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }       // 写上传时间

    // 覆盖 Object 的 toString。
    // Object 默认实现返回 "类名@哈希码"（如 Track@1a2b3c），看不出字段值；
    // 覆盖后 System.out.println(track) 和 "字符串" + track 都能打印完整字段，方便调试
    @Override
    public String toString() {
        return "Track{id=" + id                                 // 拼 id
                + ", title='" + title + "'"                     // 拼标题
                + ", originalName='" + originalName + "'"       // 拼原始文件名
                + ", storedName='" + storedName + "'"           // 拼存储文件名
                + ", sizeBytes=" + sizeBytes                    // 拼大小
                + ", contentType='" + contentType + "'"         // 拼 MIME 类型
                + ", createdAt=" + createdAt                    // 拼上传时间
                + "}";
    }
}
```

**为什么字段名和列名对得上**：MyBatis-Plus 默认开启 `map-underscore-to-camel-case`，
`originalName` 会自动映射 `original_name`，不用写 `@TableField`。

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
// 包声明：和 Track 实体同包
package io.tonika.track;

// 引入 MP 的通用 Mapper 父接口，CRUD 方法都在它里面
import com.baomidou.mybatisplus.core.mapper.BaseMapper;

// 是 interface 不是 class。
// 运行时 MP 用动态代理生成实现类，所以这里不用写实现。
// 泛型 <Track> 告诉 MP：这个 Mapper 操作 Track 对应的表（tracks）
public interface TrackMapper extends BaseMapper<Track> {

    // 这里什么都不用写，BaseMapper 已经提供：
    //   insert(track)        → INSERT INTO tracks ...
    //   selectById(1L)       → SELECT ... WHERE id = 1
    //   selectList(wrapper)  → SELECT ... WHERE ... ORDER BY ... LIMIT ...
    //   selectCount(wrapper) → SELECT COUNT(*) ... WHERE ...
    //   updateById(track)    → UPDATE ... WHERE id = ?
    //   deleteById(1L)       → DELETE ... WHERE id = 1
    //
    // 需要复杂 SQL（多表、聚合）时，在这里加方法，再配一个同名 XML。
    //
    // 这个接口之所以能被注入到 Service，靠的是启动类上的
    // @MapperScan("io.tonika.track")；没有它 Spring 找不到这个 Mapper。
}
```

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
// 包声明：必须和目录 io/tonika/track 对应
package io.tonika.track;

// ===== 下面这些 import 是"用到哪个类就引哪个"，不引就报"找不到符号" =====
import java.io.IOException;                        // transferTo 落盘会抛 IO 异常
import java.nio.file.Files;                        // Files.createDirectories 用来建目录
import java.nio.file.Path;                         // Path 是 NIO 的路径对象
import java.nio.file.Paths;                        // Paths.get 用来拼路径
import java.time.LocalDateTime;                    // 记录上传时间
import java.util.List;                             // 查询结果用 List
import java.util.Set;                              // 白名单用 Set
import java.util.UUID;                             // 生成随机文件名

import org.springframework.stereotype.Service;     // @Service：把这个类注册成 Spring bean
import org.springframework.web.multipart.MultipartFile;  // Spring 对"上传文件"的抽象

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;  // 用 Java 拼查询条件

// @Service 的作用：让 Spring 在启动时创建这个类的实例并放进容器，
// 这样 TrackController 的构造器才能拿到它。不写的话，注入时会报"找不到 bean"。
@Service
public class TrackService {

    // private：只在本类内部使用
    // static：属于类，不属于某个对象（所有实例共用一份）
    // final：引用一旦赋值不能再改，防止被误改
    // Set<String>：存放字符串的集合，自动去重
    // Set.of(...)：Java 9+ 快速创建"不可变集合"，创建后不能增删
    // contains 查找是 O(1)，比 List 快
    private static final Set<String> ALLOWED = Set.of("mp3", "wav", "ogg", "m4a", "flac");

    // private final：成员变量，构造后不可改
    // Path：路径对象（比 String 更安全，能 resolve、toAbsolutePath）
    // Paths.get("storage", "audio")：拼成 storage/audio
    // 注意：这是相对路径，相对的是"JVM 工作目录"，不是类文件所在目录
    private final Path audioDir = Paths.get("storage", "audio");

    // 成员变量：类型是 TrackMapper 接口
    // 这里只是"声明我需要它"，具体对象由构造器传进来
    // final：必须且只能在构造器（或声明处）赋值一次
    private final TrackMapper trackMapper;

    // 构造器：Spring 创建 TrackService 时调用它。
    // 单构造器时 Spring 会自动按参数类型注入，不需要写 @Autowired。
    // 为什么参数是 TrackMapper：为了让外部把"数据库访问对象"传进来，而不是自己 new
    // （TrackMapper 是接口，实现由 MP 动态生成，自己 new 不出来）
    public TrackService(TrackMapper trackMapper) {
        // 把参数存进成员变量，否则构造器结束后参数就没了，save/latest 用不到
        // this.trackMapper 指"本对象的字段"，右边的 trackMapper 指"构造器参数"
        this.trackMapper = trackMapper;

        // 【DEBUG】启动时打印一次绝对路径，确认文件到底会存到哪个目录
        System.out.println("[DEBUG] 音频目录 = " + audioDir.toAbsolutePath());
    }

    // 保存上传文件：校验 → 落盘 → 写库，最后返回入库后的实体
    // MultipartFile 是 Spring 对上传文件的封装，能取名字、大小、类型、内容
    // throws IOException：transferTo 写磁盘可能失败，声明出来交给上层处理
    public Track save(MultipartFile file, String title) throws IOException {

        // 没选文件（null）或选了空文件（0 字节）→ 直接拒绝
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("文件为空");
        }

        // 取原始文件名。getOriginalFilename() 可能返回 null（某些客户端不带文件名）
        // 三元运算 A ? B : C：A 成立取 B，否则取 C —— 这里 null 就兜底成 "unknown"
        String original = file.getOriginalFilename() == null ? "unknown" : file.getOriginalFilename();

        // 找最后一个 "." 的下标（从 0 开始），找不到返回 -1
        // 用 lastIndexOf 不用 indexOf：文件名可能有多个点，如 my.song.v2.mp3
        int dot = original.lastIndexOf('.');

        // dot >= 0 表示找到了点
        // substring(dot + 1) 从点的下一位截到末尾；toLowerCase() 转小写（MP3 → mp3）
        // 没找到点就是空字符串，后面会被白名单拒绝
        String ext = dot >= 0 ? original.substring(dot + 1).toLowerCase() : "";

        // 不在白名单里 → 主动抛异常，中断流程
        // 这个异常会被 GlobalExceptionHandler 接住，转成 {"code":400,"message":"..."}
        if (!ALLOWED.contains(ext)) {
            throw new IllegalArgumentException("不支持的格式：" + ext);
        }

        // 建目录：已存在不报错；父目录不存在会一起创建
        Files.createDirectories(audioDir);

        // 用随机 UUID 当文件名，避免：重名覆盖、中文路径问题、../../ 路径穿越
        // 保留原扩展名，方便以后按类型处理
        String storedName = UUID.randomUUID() + "." + ext;

        // resolve：在目录后面拼文件名 → storage/audio/xxx.mp3
        // toAbsolutePath：转绝对路径。必须转！否则 transferTo 会相对临时目录解析，文件存到意外位置
        Path targetPath = audioDir.resolve(storedName).toAbsolutePath();

        // 【DEBUG】打印落盘路径，方便去磁盘上核对文件是否存在
        System.out.println("[DEBUG] 落盘路径 = " + targetPath);

        // 把上传的内容写到磁盘
        file.transferTo(targetPath);

        // new Track()：创建实体对象，一行记录对应一个对象
        Track track = new Track();

        // 标题：用户传了就 trim 后使用；没传或只有空格，就用原始文件名
        // isBlank() 能挡住 "" 和 "   " 两种空
        track.setTitle(title == null || title.isBlank() ? original : title.trim());

        // 原始文件名：给用户看的
        track.setOriginalName(original);

        // 存储文件名：服务器上真实的名字（UUID）
        track.setStoredName(storedName);

        // 文件大小：字节数
        track.setSizeBytes(file.getSize());

        // MIME 类型：如 audio/mpeg
        track.setContentType(file.getContentType());

        // 上传时间：由应用层给（不依赖数据库默认值），保证对象里立刻有值
        track.setCreatedAt(LocalDateTime.now());

        // 执行 INSERT。成功后 MP 会把数据库生成的自增 id 回填到 track.getId()
        trackMapper.insert(track);

        // 【DEBUG】打印整个对象：因为 Track 写了 toString()，能看到所有字段（含 id）
        System.out.println("[DEBUG] 入库成功 -> " + track);

        // 返回入库后的对象，Controller 会把它包进 ApiResponse
        return track;
    }

    // 查最近 50 条记录
    public List<Track> latest() {

        // QueryWrapper：用 Java 代码拼 SQL 条件，不用手写 SQL 字符串
        // 泛型 <Track> 是为了让编译器检查列名等方法调用
        QueryWrapper<Track> q = new QueryWrapper<>();

        // orderByDesc("id")：拼 ORDER BY id DESC，id 大的（新的）在前
        // .last("limit 50")：在 SQL 末尾追加 limit 50
        //   last 是 Join 接口的 default 方法，参数原样拼接到 SQL 末尾，不做转义
        //   所以这里只能放常量；如果放用户输入会有 SQL 注入风险
        q.orderByDesc("id").last("limit 50");

        // selectList(q)：这一刻才真正执行 SQL
        // MP 读 q 里的片段 → 生成完整 SQL → JDBC 发给 MySQL → 把结果映射成 List<Track>
        List<Track> list = trackMapper.selectList(q);

        // 【DEBUG】打印查到的条数，确认查询是否命中
        System.out.println("[DEBUG] 查询到 " + list.size() + " 条记录");

        return list;
    }
}
```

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
// 包声明：和 Service 同包
package io.tonika.track;

// ===== import：用到哪个类就引哪个 =====
import java.io.IOException;                           // 存文件可能抛 IO 异常
import java.util.List;                                // list() 的返回类型

import org.springframework.web.bind.annotation.GetMapping;      // 把 GET 请求绑到方法
import org.springframework.web.bind.annotation.PostMapping;     // 把 POST 请求绑到方法
import org.springframework.web.bind.annotation.RequestMapping;  // 给整个类加 URL 前缀
import org.springframework.web.bind.annotation.RequestParam;    // 取请求里的参数
import org.springframework.web.bind.annotation.RestController;  // 返回值直接当响应体
import org.springframework.web.multipart.MultipartFile;         // 接收上传的文件

import io.tonika.web.ApiResponse;                     // 跨包使用，必须 import（同包才不用）

// @RestController = @Controller + @ResponseBody
//   含义：这个类的每个方法，返回值直接写进 HTTP 响应体（被 Jackson 转成 JSON），
//   不去找模板页面。前后端分离项目一律用它。
@RestController
// @RequestMapping("/api/tracks") 是"类级前缀"：
//   下面方法上的路径都会自动拼在它后面，最终 URL = /api/tracks + 方法路径
@RequestMapping("/api/tracks")
public class TrackController {

    // 成员变量：类型是 TrackService，表示"这个 Controller 需要业务层帮忙"
    // private：只在本类内用
    // final：构造完成后不能再指向别的对象（防止运行时被替换成另一个实现）
    // 为什么类型是 Service 而不是 Mapper：Controller 只跟业务层打交道，
    // 直接调 Mapper 会把"业务规则"漏到接口层，以后复用/测试都麻烦
    private final TrackService trackService;

    // 构造器：Spring 创建 TrackController 时会调用它。
    // 为什么参数是 TrackService：Spring 看到构造器需要一个 TrackService，
    //   就去容器里找已经创建好的那个 bean 传进来 —— 这叫"构造器注入"。
    // 为什么不用写 @Autowired：这个类只有一个构造器，Spring 4.3+ 会自动用它注入。
    // 为什么不能在这里 new TrackService()：
    //   TrackService 自己也需要 TrackMapper，而 TrackMapper 是接口、
    //   实现由 Spring 动态生成，手动 new 拿不到；
    //   而且 new 出来的对象不受容器管理，会丢掉单例、事务代理等能力。
    public TrackController(TrackService trackService) {
        // 把 Spring 传进来的对象保存到成员变量。
        // 必须存：构造器参数是局部变量，构造器执行完就没了，
        // 下面的 upload() / list() 要靠这个成员变量调用 Service。
        this.trackService = trackService;
    }

    // 上传接口：POST /api/tracks
    // 请求格式必须是 multipart/form-data（表单里带文件）
    @PostMapping
    public ApiResponse<Track> upload(

            // @RequestParam("file")：从请求里取名为 file 的字段
            // 名字必须和前端 FormData.append('file', ...) 完全一致
            // MultipartFile：Spring 对上传文件的封装
            @RequestParam("file") MultipartFile file,

            // @RequestParam(value = "title", required = false)：
            //   取名为 title 的字段；required = false 表示可以不传
            // 不写 required = false 时，前端不传就会报 400
            @RequestParam(value = "title", required = false) String title

    // throws IOException：save() 里 transferTo 写磁盘可能抛 IO 异常，
    // 这里声明出来，由全局异常处理器统一处理
    ) throws IOException {

        // 【DEBUG】打印 HTTP 层收到的参数，确认前端传对了
        // file 可能为 null（没传文件），所以先判空再取文件名
        System.out.println("[DEBUG] POST /api/tracks title=" + title
                + ", file=" + (file == null ? "null" : file.getOriginalFilename())
                + ", size=" + (file == null ? 0 : file.getSize()));

        // 调业务层保存，再把结果包成统一响应壳（code=0, data=Track）
        // 返回类型 ApiResponse<Track> 表示：data 字段里装一个 Track
        return ApiResponse.ok(trackService.save(file, title));
    }

    // 列表接口：GET /api/tracks
    @GetMapping
    public ApiResponse<List<Track>> list() {          // data 里装的是一个 Track 列表

        // 调业务层查询，包成统一响应壳返回
        return ApiResponse.ok(trackService.latest());
    }
}
```

> `@RequestParam("file")` 的名字必须和前端 `FormData.append('file', ...)` 完全一致，
> 否则报 `Required part 'file' is not present`。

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
// 包声明：和 ApiResponse 同包
package io.tonika.web;

// 三个 import：
import org.springframework.web.bind.annotation.ExceptionHandler;       // 指定"处理哪种异常"
import org.springframework.web.bind.annotation.RestControllerAdvice;  // 全局拦截所有 Controller
import org.springframework.web.multipart.MaxUploadSizeExceededException;  // 文件超限异常

// @RestControllerAdvice：作用于所有 @RestController 的"切面"。
// 作用：任何 Controller 里抛出的异常，都会先到这里，而不是直接变成 500 页面。
// 为什么需要：没有它，Service 里 throw 的异常会返回 500 + 一大段堆栈，
// 前端只能看到"请求失败"，看不到"不支持的格式：txt"这种原因。
@RestControllerAdvice
public class GlobalExceptionHandler {

    // @ExceptionHandler(IllegalArgumentException.class)：
    //   只处理 IllegalArgumentException 这一种，别的异常不受影响
    // 参数 e 就是被捕获的那个异常对象
    @ExceptionHandler(IllegalArgumentException.class)
    public ApiResponse<Void> handleBadRequest(IllegalArgumentException e) {

        // 【DEBUG】打印异常类型和消息，方便定位是哪一步抛的
        System.out.println("[DEBUG] 业务异常: " + e.getClass().getSimpleName() + " - " + e.getMessage());

        // 返回统一响应壳：code=400，data 为 null（所以泛型用 Void）
        // 注意这里 HTTP 状态码仍是 200，靠业务码 400 表达错误 —— 见下面说明
        return ApiResponse.fail(400, e.getMessage());
    }

    // @ExceptionHandler(MaxUploadSizeExceededException.class)：
    //   只处理"上传文件超过 multipart 限制"这一种
    // 这个异常由 Spring 自己抛出，不是我们 throw 的
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ApiResponse<Void> handleTooLarge(MaxUploadSizeExceededException e) {

        // 【DEBUG】打印一下，确认是"超限"而不是别的错
        System.out.println("[DEBUG] 文件超过大小限制: " + e.getMessage());

        // code=413（HTTP 语义里的 Payload Too Large），消息给人看
        return ApiResponse.fail(413, "文件超过大小限制");
    }
}
```

**设计说明**：这里返回 HTTP 200 + `code=400`，而不是真正的 400 状态码。
因为前端的 `client.js` 约定"HTTP 非 2xx 就抛 `请求失败：HTTP xxx`"，会丢掉后端给的具体原因；
返回 200 + 业务码，前端就能显示"不支持的格式：txt"这种可读信息。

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
// 包声明：这是根包，io.tonika 下面所有子包都会被扫描
package io.tonika;

// @MapperScan 来自 MyBatis 的 Spring 集成包
import org.mybatis.spring.annotation.MapperScan;
// SpringApplication.run 在这里
import org.springframework.boot.SpringApplication;
// 三合一注解
import org.springframework.boot.autoconfigure.SpringBootApplication;

// @SpringBootApplication = 三个注解的合集：
//   ① @Configuration        —— 这个类是配置类
//   ② @EnableAutoConfiguration —— 按依赖自动配置（看到 MySQL 驱动就配数据源等）
//   ③ @ComponentScan        —— 扫描"当前包及子包"下的 @Component/@Service/@RestController
// 因为本类在 io.tonika，所以 io.tonika.* 下的类都会被找到
@SpringBootApplication

// @MapperScan("io.tonika.track")：
//   告诉 MyBatis-Plus 去这个包下找 Mapper 接口，并为每个接口生成代理实现、注册成 bean。
//   不写的话，TrackService 构造器要注入 TrackMapper 时会报
//   "required a bean of type 'TrackMapper' that could not be found"。
@MapperScan("io.tonika.track")
public class TonikaApplication {

    // main 是 Java 程序入口，JVM 启动时执行这一行
    public static void main(String[] args) {

        // SpringApplication.run 做一整套启动：
        //   创建容器 → 扫描并实例化 bean → 读 application.properties
        //   → 连数据库 → Flyway 执行迁移 → 启动 Tomcat → 注册 Mapper
        // 参数 1：启动类（告诉它从哪个包开始扫描）
        // 参数 2：命令行参数（这里用不到，原样传进去）
        SpringApplication.run(TonikaApplication.class, args);
    }
}
```

不加会报：
`Field trackMapper in ... required a bean of type 'io.tonika.track.TrackMapper' that could not be found`。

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

#### 这些 `[DEBUG]` 打印长什么样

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
// @ = src 目录的别名（在 vite.config.js 里配的）
// 从 src/config.js 引入配置对象，里面有 apiBase = '/api'
import { config } from '@/config'

// ========== 统一响应处理 ==========
// 入参 res：fetch 返回的 Response 对象，包含状态码和响应体
async function handle(res) {

  // res.ok 是布尔值：HTTP 状态码在 200-299 时为 true
  if (!res.ok) {
    // 非 2xx（404 / 500 / 401）→ 抛出，页面用 catch 捕获并显示
    throw new Error(`请求失败：HTTP ${res.status}`)
  }

  // res.json() 是异步方法：把响应体文本解析成 JS 对象，所以要 await
  const body = await res.json()

  // 后端约定：code === 0 才是成功，其它数字都是业务错误
  if (body.code !== 0) {
    // 抛后端返回的 message；message 为空时用兜底文案
    throw new Error(body.message || '业务错误')
  }

  // 只把 data 返回给页面，页面不用关心 { code, message, data } 这层壳
  return body.data
}

// ========== JSON 请求（GET / 普通 POST 都用它）==========
// path：接口路径，如 '/tracks'
// init：可选配置，如 { method: 'POST', body: ... }
async function request(path, init) {

  const res = await fetch(`${config.apiBase}${path}`, {   // 拼成 /api/tracks 后发请求

    ...init,                                              // 展开：把调用方的 method/body 合并进来

    headers: {
      'Content-Type': 'application/json',                 // 声明请求体是 JSON
      ...(init?.headers ?? {}),                           // 调用方传了 headers 就合并（同名覆盖）
      // ?. 可选链：init 为 undefined 时不再往下取
      // ?? 空值合并：左边是 null/undefined 时用 {} 兜底
    },
  })

  return handle(res)                                      // 交给统一处理
}

// ========== 文件上传（请求体必须是 FormData）==========
async function upload(path, formData) {

  const res = await fetch(`${config.apiBase}${path}`, {   // 拼成 /api/tracks

    method: 'POST',                                       // 上传用 POST

    body: formData,                                       // FormData 就是 multipart 请求体

    // 这里故意不设 Content-Type：
    // 浏览器会自动生成 multipart/form-data; boundary=xxx
    // 手动设成 application/json 会导致后端解析失败
  })

  return handle(res)                                      // 同样走统一处理
}

// ========== 对外暴露的接口集合 ==========
// 页面里通过 api.xxx() 调用；以后加接口就在这里加一行
export const api = {
  ping: () => request('/ping'),                            // GET  /api/ping
  listTracks: () => request('/tracks'),                    // GET  /api/tracks
  uploadTrack: (formData) => upload('/tracks', formData),  // POST /api/tracks
}
```

### 7.2 新建 `frontend/src/views/TracksView.vue`

> **前置**：`frontend/src/api/client.js` 里已经有 `api.listTracks` / `api.uploadTrack`（§7.1）。

```vue
<script setup>
// <script setup>：Vue 3 组合式 API 简写，块里的顶层变量/函数自动对模板可用
// ref：创建"响应式变量"；onMounted：组件挂载完成后执行一次
import { onMounted, ref } from 'vue'

// 引入请求方法集合（§7.1）
import { api } from '@/api/client'

// 列表数据。ref([])：初值是空数组，赋值时写 tracks.value = [...]
const tracks = ref([])

// 用户填的标题。ref('')：初值空字符串
const title = ref('')

// 选中的文件对象。没选时是 null
const file = ref(null)

// 是否正在上传。true 时按钮禁用，防止重复提交
const busy = ref(false)

// 错误提示文字。空字符串表示没有错误
const error = ref('')

// 拉列表：async 表示内部可以用 await
async function load() {
  try {
    // await：等请求返回；返回值是 data（client.js 已经剥掉了外壳）
    tracks.value = await api.listTracks()
  } catch (e) {
    // 请求失败：把错误信息存到 error，模板里会显示出来
    error.value = e.message
  }
}

// 原生 <input type="file"> 的 change 事件处理
function onFileChange(event) {
  // event.target 是触发事件的元素（那个 input）
  // files 是 FileList；?. 防止它是 null；[0] 取第一个文件
  // ?? null：没有文件时用 null 兜底
  file.value = event.target.files?.[0] ?? null
}

// 点"上传"按钮
async function submit() {
  // 没选文件就直接提示并结束，不发请求
  if (!file.value) {
    error.value = '请先选择文件'
    return
  }

  // 标记上传中 → 模板里按钮变禁用
  busy.value = true

  // 清空上一次的错误
  error.value = ''

  try {
    // 构造 multipart 请求体
    const fd = new FormData()

    // 追加文件字段。字段名 'file' 必须和后端 @RequestParam("file") 一致
    fd.append('file', file.value)

    // 标题非空才追加（空字符串没必要传）
    if (title.value) {
      fd.append('title', title.value)   // 对应后端 @RequestParam("title")
    }

    // 发请求；await 等它完成
    await api.uploadTrack(fd)

    // 成功后清空表单
    file.value = null
    title.value = ''

    // 重新拉列表，显示新记录
    await load()
  } catch (e) {
    // 上传失败：显示后端给的原因（如"不支持的格式：txt"）
    error.value = e.message
  } finally {
    // finally 无论成功失败都会执行：恢复按钮
    busy.value = false
  }
}

// 把字节数格式化成 MB 显示
function sizeText(bytes) {
  // 1024*1024 = 1MB；toFixed(2) 保留两位小数
  return (bytes / 1024 / 1024).toFixed(2) + ' MB'
}

// 组件挂载后自动拉一次列表
onMounted(load)
</script>

<template>
  <!-- 页面标题 -->
  <h1 class="title">我的曲库</h1>

  <!-- 上传区 -->
  <section class="card">
    <h2>上传音频</h2>

    <div class="row">
      <!-- v-model：输入框和 title 双向绑定（输入即改 title，改 title 即改输入框） -->
      <input type="text" v-model="title" placeholder="标题（可选，默认用文件名）" />

      <!-- 原生文件选择控件；选完触发 onFileChange -->
      <input type="file" accept="audio/*" @change="onFileChange" />

      <!-- :disabled 是 v-bind 简写：busy 为真时按钮禁用 -->
      <!-- @click 是 v-on:click 简写：点击时调 submit -->
      <button class="btn" :disabled="busy" @click="submit">
        {{ busy ? '上传中…' : '上传' }}
      </button>
    </div>

    <!-- v-if：error 非空才渲染这一行 -->
    <p v-if="error" class="err">{{ error }}</p>
  </section>

  <!-- 列表区 -->
  <section class="card">
    <h2>曲库（最近 50 条）</h2>

    <!-- v-if="tracks.length"：数组非空才渲染表格；为空走下面的 v-else -->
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
        <!-- v-for：循环渲染；:key 给每行唯一标识，Vue 靠它复用/更新节点 -->
        <tr v-for="t in tracks" :key="t.id">
          <td>{{ t.id }}</td>                    <!-- {{ }} 插值：把值渲染成文本 -->
          <td>{{ t.title }}</td>
          <td>{{ t.originalName }}</td>
          <td>{{ sizeText(t.sizeBytes) }}</td>   <!-- 模板里也能调函数 -->
          <td>{{ t.createdAt }}</td>
        </tr>
      </tbody>
    </table>

    <!-- v-else：与上面 v-if 配对 -->
    <p v-else class="hint">还没有记录，先上传一个。</p>
  </section>
</template>

<style scoped>
/* scoped：这些样式只作用于本组件，不会污染全局 */
.title { margin: 0 0 16px; font-size: 24px; }            /* 页面标题：底部留 16px */
.card { border: 1px solid var(--line); border-radius: 10px; background: #fff; padding: 20px 22px; margin-bottom: 18px; }  /* 卡片：边框+圆角+白底+内边距 */
.card h2 { margin: 0 0 12px; font-size: 16px; }          /* 卡片小标题 */
.row { display: flex; gap: 10px; align-items: center; flex-wrap: wrap; }  /* 横向排列，放不下自动换行 */
.row input[type='text'] { border: 1px solid var(--line); border-radius: 6px; padding: 8px 10px; min-width: 220px; }  /* 标题输入框 */
.btn { border: 1px solid var(--accent); background: var(--accent); color: #fff; border-radius: 6px; padding: 8px 16px; cursor: pointer; }  /* 主按钮 */
.btn:disabled { opacity: 0.6; cursor: default; }         /* 禁用态：变灰、鼠标不变手型 */
.table { width: 100%; border-collapse: collapse; font-size: 14px; }  /* 表格：占满宽度，去掉双线边框 */
.table th, .table td { border-bottom: 1px solid var(--line); padding: 8px 6px; text-align: left; }  /* 单元格：下边框 + 内边距 + 左对齐 */
.hint { color: var(--muted); font-size: 13px; }          /* 提示文字：次要颜色 */
.err { color: #b42318; font-size: 13px; margin: 10px 0 0; }  /* 错误文字：红色 */
</style>
```

### 7.3 注册路由 `frontend/src/router/index.js`

> **前置**：`frontend/src/views/TracksView.vue` 已存在（§7.2），否则 Vite 报 `Failed to resolve import`。

```js
// createRouter：创建路由实例
// createWebHistory：History 模式（URL 里没有 #）
import { createRouter, createWebHistory } from 'vue-router'

// h：创建 vnode 的函数；下面内联组件要用
import { h } from 'vue'

// 创建路由实例
const router = createRouter({

  // 使用 History 模式；BASE_URL 是 Vite 注入的部署基础路径，默认 '/'
  history: createWebHistory(import.meta.env.BASE_URL),

  // 路由表：数组里每个对象 = 一条规则
  routes: [

    {
      // 地址栏访问 / 时匹配这条
      path: '/',
      // 路由名，可用于 router.push({ name: 'home' })
      name: 'home',
      // 渲染哪个组件
      // () => import(...) 是懒加载：访问这个路径时才下载对应代码
      // 如果写成 component: HomeView（顶部 import），就会打进主包、首屏加载
      component: () => import('@/views/HomeView.vue'),
    },

    {
      path: '/tracks',        // 访问 /tracks 时匹配
      name: 'tracks',
      component: () => import('@/views/TracksView.vue'),   // 同样懒加载
    },

    {
      path: '/about',
      name: 'about',
      // 不建文件的内联组件：只能给 render 函数
      // 不能写 template: '<div>...</div>'，因为 Vite 默认的 Vue 是 runtime-only，不带模板编译器
      component: { render: () => h('div', 'About Page') },
    },
  ],
})

// 导出给 main.js 使用（app.use(router)）
export default router
```

### 7.4 顶栏加导航 `frontend/src/App.vue`

> **前置**：路由里已经有 `/tracks`。

```vue
<script setup>
// RouterLink：渲染成 <a>，点击由路由接管，不刷新页面
// RouterView：路由出口，当前 URL 匹配到的组件渲染在这里
import { RouterLink, RouterView } from 'vue-router'
</script>

<template>
  <!-- 顶栏 -->
  <header class="topbar">
    <strong class="brand">Tonika</strong>              <!-- 站点名 -->
    <span class="sub">拆曲 · 阶段一骨架</span>         <!-- 副标题 -->

    <!-- 导航区 -->
    <nav class="nav">
      <RouterLink to="/">首页</RouterLink>             <!-- 跳转到 / -->
      <RouterLink to="/tracks">曲库</RouterLink>       <!-- 跳转到 /tracks -->
    </nav>
  </header>

  <!-- 页面主体：路由匹配到的组件渲染在这里 -->
  <main class="page">
    <RouterView />
  </main>
</template>

<style>
/* 没有 scoped：全局样式 */
.nav { margin-left: auto; display: flex; gap: 14px; }
/* margin-left: auto 把导航推到右边；flex + gap 让链接横向排列 */

.nav a { color: var(--muted); text-decoration: none; font-size: 14px; }
/* 去掉下划线，用次要文字色 */

.nav a.router-link-active { color: var(--accent); }
/* router-link-active 是 RouterLink 在当前路由上自动加的类，用来高亮 */
</style>
```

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
