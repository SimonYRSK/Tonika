# Tonika 从零搭建 Tutorial

> 这份文档是给你**从空目录开始自己敲**用的，不是让你拷我的骨架。
> 每一步都写了：敲什么命令、新建什么文件、文件里写什么、怎么验证对不对。
> **每一步的"验证点"没过，不要往下走。**

---

## 0. 先明确三条服务

| 服务 | 端口 | 谁负责 | 依赖谁 |
|---|---|---|---|
| MySQL | 3306 | `brew services` 后台常驻 | 无 |
| 后端 Spring Boot | 8080 | 你的终端跑 `./mvnw spring-boot:run` | P3 之后才依赖 MySQL |
| 前端 Vite | 5173 | 你的终端跑 `pnpm dev` | 调接口时依赖后端 |

启动顺序：**MySQL（一次即可）→ 后端 → 前端**。
停止：`Ctrl+C` 停后端和前端；MySQL 用 `brew services stop mysql@8.4`。

---

## 1. 环境

| 工具 | 版本 | 检查命令 |
|---|---|---|
| JDK | 21 | `java -version` |
| Maven | 3.10.2（用 `./mvnw` 也行） | `mvn -v` |
| MySQL | 8.4 | `mysql -u root -e "select version();"` |
| Node | 24 | `node -v` |
| pnpm | 11 | `pnpm -v` |

`java` 找不到时，`~/.zshrc` 里要有：

```bash
export JAVA_HOME="/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home"
export PATH="$JAVA_HOME/bin:$PATH"
```

> **注意**：`start.spring.io` 在部分网络环境下 IPv6 会 `Connection reset`。
> 命令行下载时加 `-4` 强制 IPv4；浏览器打不开时，用下面的 curl 方式。

---

## 2. 先把两个原始工程"创建"出来

到这里 `~/myrepo/Tonika` 还是空的。**先创建，再谈启动。**

```bash
mkdir -p ~/myrepo/Tonika
cd ~/myrepo/Tonika
ls -A          # 应该什么也没有
```

### 2.1 创建 `backend/`（Spring Boot 官方工程）

> **先澄清一个常见误解**：这个 zip 只有 **15 KB**，里面就是 `pom.xml` + 4 个文本文件，
> **一个 jar 都没有**。依赖（本项目约 **150 MB**）是第一次 `./mvnw` 构建时，
> 由 Maven 从中央仓库下载到 `~/.m2/repository` 的。
> 所以不存在"先在本地下好依赖再创建工程"——没有 `pom.xml`，Maven 根本不知道要下载什么。

三种创建方式**产物完全一样**（背后都是同一个 start.spring.io 服务），挑一种即可：

| 方式 | 适合谁 | 可靠性 |
|---|---|---|
| A. 命令行 curl | 有终端就行，可复现 | ✅ 实测一条命令到底 |
| B. IDEA 向导 | 用 IDEA 且带 Spring 支持 | ✅ 图形化，等价 |
| C. 网站下载 zip | 用其它编辑器 | ⚠️ 要自己确认文件下下来了、名字对得上 |

**方式 A：命令行 curl（推荐，实测可用）**

```bash
cd ~/myrepo/Tonika
curl -4 -o backend.zip \
  "https://start.spring.io/starter.zip?type=maven-project&language=java&bootVersion=4.2.0&baseDir=backend&groupId=io.tonika&artifactId=tonika-backend&name=tonika&packageName=io.tonika&packaging=jar&javaVersion=21&dependencies=web,validation"
unzip -q backend.zip && rm backend.zip
ls                    # 直接就是 backend/
```

三个要点：

- `-4` 强制 IPv4——`start.spring.io` 的 IPv6 在部分网络下会 `Connection reset`
- `baseDir=backend` 让 zip 自带一层 `backend/` 目录，解压即用，**不用自己 mkdir**
- 下载的 zip 约 **15 KB**，不含任何依赖 jar

**方式 B：IDEA 向导（等价，图形化）**

参数：

| 字段 | 值 |
|---|---|
| Group | `io.tonika` |
| Artifact | `backend` |
| Name | `tonika` |
| Package name | `io.tonika` |
| Java | 21 |
| Type | Maven |
| Dependencies | Spring Web、Validation |

步骤：

1. `File → New → Project`，左侧选 **Spring Boot**（部分版本叫 Spring Initializr）
2. 按上表填 Group / Artifact / Name / Package / Java / Type，Dependencies 勾 Spring Web + Validation
3. **Location 填 `~/myrepo/Tonika`** —— 它会在里面建一个 `backend/` 目录
4. Finish。IDEA 自动建目录、导入 Maven、开始下载依赖（第一次几分钟）

> 两点提醒：
> 1. 向导的 Artifact 会同时当 artifactId 和目录名，所以想让目录叫 `backend`，Artifact 就填 `backend`。
>    如果坚持 artifactId 是 `tonika-backend`，创建完去 `pom.xml` 改一行，再 `Reload Maven Project`。
> 2. 只有 **Ultimate**（或装了 Spring 插件的版本）才有这个向导；Community 版没有，
>    用方式 A 或 C 生成后再用 IDEA `Open` 打开。


**验证 `backend/` 创建成功**

```bash
cd ~/myrepo/Tonika/backend
ls                          # mvnw  mvnw.cmd  pom.xml  src  .mvn  ...
grep -A1 'spring-boot-starter-parent' pom.xml   # 能看到版本号
```

### 2.2 创建 `frontend/`（Vue 官方工程）

```bash
cd ~/myrepo/Tonika
pnpm --config.registry=https://registry.npmmirror.com dlx create-vue@latest frontend \
  --bare --router --pinia --vitest --eslint --prettier
```

最后一个参数 `frontend` 就是**新建目录的名字**，所以这里不需要再 `mv`。

- 目录已存在且非空时它会问你要不要覆盖；加 `--force` 直接覆盖
- 生成完它只打印提示，**依赖还没装**，要单独跑一次 install

**验证并装依赖**

```bash
cd ~/myrepo/Tonika/frontend
ls                          # index.html  package.json  src  vite.config.js  ...
pnpm --config.registry=https://registry.npmmirror.com install
ls node_modules >/dev/null && echo "依赖已安装"
```

### 2.3 创建完应该长这样

```text
~/myrepo/Tonika/
├── backend/     ← Spring Boot 4.2.0（官方生成）
└── frontend/    ← Vue 3 + Vite（官方生成）
```

```bash
cd ~/myrepo/Tonika && ls -1
# backend
# frontend
```

**验证点**：两个目录都在、名字完全一致（`backend` / `frontend`，不是 `tonika-backend` / `frontend-main` 之类）。
名字不对，后面 20 条命令全部要改。

---

## 3. 原始 Spring Boot 工程：启动 → 改配置

> **后端必须用官方 Spring Boot 工程做底**，不要手写 pom 从零拼。
> **创建**（IDEA / 网站 / 命令行三种方式）见 §2.1；这一节只讲参数、启动和改造。

### 3.1 生成参数（三种方式共用）

| 项 | 值 |
|---|---|
| Project | Maven |
| Language | Java |
| Spring Boot | 4.2.0 |
| Group | `io.tonika` |
| Artifact | `tonika-backend` |
| Name | `tonika` |
| Package name | `io.tonika` |
| Packaging | Jar |
| Java | 21 |
| Dependencies | **Spring Web**、**Validation** |

> 用 **IDEA 向导**时，Artifact 填 `backend`（否则目录会叫 `tonika-backend`）；
> 想让 artifactId 也是 `tonika-backend`，创建完改 `pom.xml` 那一行再 Reload 即可。
>
> **参数填错最常见的后果**：包名变成 `com.example.tonika`，后面所有 `io.tonika` 的路径全对不上。
> 生成完立刻看一眼 `src/main/java/` 下的目录层级。

### 3.2 解压后每个文件是什么

```text
backend/
├── mvnw                        # Maven Wrapper（macOS/Linux）
├── mvnw.cmd                    # Maven Wrapper（Windows）
├── .mvn/wrapper/maven-wrapper.properties   # wrapper 下载哪个 Maven
├── pom.xml                     # ★ 构建文件，唯一重要的
├── .gitignore
├── HELP.md                     # 自动生成的文档链接（可以直接删）
└── src/
    ├── main/
    │   ├── java/io/tonika/TonikaApplication.java      # 入口类
    │   └── resources/
    │       ├── application.properties                 # 配置
    │       ├── static/                               # 静态资源（空）
    │       └── templates/                            # 模板（空）
    └── test/java/io/tonika/TonikaApplicationTests.java  # 空的 contextLoads 测试
```

**这就是"原始工程"：一个入口类 + 一个配置 + 一个空测试，没有任何业务。**
`static/`、`templates/` 是给服务端渲染用的，我们前后端分离，用不上，留着不管。

### 3.3 必须先改的一处：版本号

打开 `backend/pom.xml`，看 `<parent>` 里：

```xml
<version>4.2.0.RELEASE</version>   <!-- ❌ 这个版本在 Maven 中央仓库不存在 -->
```

改成：

```xml
<version>4.2.0</version>           <!-- ✅ 真实存在的版本 -->
```

**为什么**：`4.2.0.RELEASE` 是 Initializr 的版本 *id*，Maven 中央仓库里只有 `4.2.0`。
不改的话一构建就是 `Could not resolve ... 4.2.0.RELEASE`。

> 顺带说清楚：Spring Boot 4 把 starter 改名了。
> 你看到的依赖是 `spring-boot-starter-webmvc`，它等价于 3.x 时代的 `spring-boot-starter-web`。
> 网上老教程写 `spring-boot-starter-web`，在 4.x 里不适用。

### 3.4 启动原始工程（此时它什么都没有）

```bash
cd backend
./mvnw spring-boot:run
```

看到这两行就算成功：

```text
 :: Spring Boot ::                (v4.2.0)
Tomcat started on port 8080
```

**验证点**：

```bash
curl -i localhost:8080        # 返回 404 + White Label Error Page —— 正常，因为没有接口
```

> 第一次跑会下载几十 MB 依赖，慢是正常的。之后是秒级。

### 3.5 启动后要改哪些配置

| 位置 | 改什么 | 什么时候改 |
|---|---|---|
| `pom.xml` 的 `<parent><version>` | `4.2.0.RELEASE` → `4.2.0` | **立刻改，否则跑不起来** |
| `src/main/resources/application.properties` | `server.port` | 只有 8080 被占用时才改，默认就是 8080 |
| `application.properties` | `logging.level.io.tonika=DEBUG` | 想看清楚自己的日志时加 |
| `application.properties` | 数据库四件套 | **P3 接 MySQL 时再加**，现在别加 |
| 包名 / 类名 | 不用改 | 上面生成参数已经定好了 |

改完 `application.properties` 大概长这样：

```properties
spring.application.name=tonika
server.port=8080
logging.level.io.tonika=DEBUG
```

### 3.6 通用套路：任何 Spring Boot 项目，创建后怎么最快看到结果

> 这一节和 Tonika 无关，换成你自己的包名、自己的项目名，步骤完全一样。
> **顺序不能乱**：先证明它能启动，再证明它能响应。

#### 第 1 步：什么都别改，先启动

```bash
cd backend
./mvnw spring-boot:run
```

看到这两行才算成功：

```text
 :: Spring Boot ::                (v4.2.0)
Tomcat started on port 8080
```

**这一步在验证什么**：JDK、Maven、依赖下载、端口，四样都对。
**启动不了就先修环境，不要改代码**——这时候改代码只会多一个变量。

#### 第 2 步：浏览器打开，看到 404 是正常的

访问 <http://localhost:8080>，会看到 Whitelabel Error Page 或 404。

**为什么**：项目里一个"路由"都没有。**启动成功 ≠ 有接口**。
这一步只是确认"服务器在听"。

#### 第 3 步：新建一个类，让它回一句话

**不要改启动类**（`XxxApplication.java`）。启动类只负责启动，加业务进去会让它越来越乱。

新建文件：`src/main/java/io/tonika/HelloController.java`

```java
package io.tonika;                                              // 包名：必须和启动类同包，或在它的子包下

import org.springframework.web.bind.annotation.GetMapping;      // 用到哪个注解，就 import 哪个类
import org.springframework.web.bind.annotation.RestController;

@RestController                                                 // 这个类的方法，返回值直接当响应内容
public class HelloController {                                  // 类名必须和文件名一致

    @GetMapping("/hello")                                       // 访问 GET /hello 时执行下面这个方法
    public String hello() {                                     // 无参，返回 String
        return "hello tonika";                                  // 这行字符串就是浏览器的响应体
    }
}
```

> **动手试试**：在 `return` 前加一行
> `System.out.println("有人访问了 /hello");`
> 重启后 `curl localhost:8080/hello`，回终端看有没有打印——这是最原始也最可靠的调试方式。

> **为什么是"新建类"而不是"改启动类"**：
> `@SpringBootApplication` 会扫描**它自己所在包及其子包**，所以只要新类放在 `io.tonika` 下面，
> 不用注册、不用配置，自动生效。启动类保持 6 行，永远不用动。

#### 第 4 步：重启 + 验证

`spring-boot:run` 不会热加载新类，**必须按 `Ctrl+C` 停掉再启动**：

```bash
./mvnw spring-boot:run
```

另开一个终端：

```bash
curl localhost:8080/hello
# hello tonika
```

浏览器打开 <http://localhost:8080/hello> 也一样。

#### 第 5 步（可选）：让它返回 JSON

```java
import java.util.Map;                    // Map 是 JDK 自带的集合接口，不用额外依赖

@GetMapping("/hello")                    // URL 不变，还是 GET /hello
public Map<String, String> hello() {     // 这次返回 Map 而不是 String
    return Map.of("msg", "hello tonika"); // Map.of：快速创建不可变 Map，key/value 都是 String
}
```

> 为什么返回 Map 就自动变 JSON：Spring 看到返回的不是 String，会交给 Jackson 序列化。
> 所以 `Map.of("msg", ...)` 会被写成 `{"msg":"hello tonika"}`——**返回对象 = 返回 JSON**，不用手拼字符串。

浏览器看到 `{"msg":"hello tonika"}`。**返回对象就自动变 JSON**，不用手写。

#### 一个项目能有几个控制器？

**没有上限。** 数量由"有多少组 URL"决定，跟项目大小无关。1 个能跑，50 个也正常。

组织原则：**一个控制器管一类资源**。

| 写法 | 结果 |
|---|---|
| `HelloController` + `TrackController` + `SongController` | ✅ 一类资源一个类，好找、好测 |
| 所有接口都塞进同一个类 | ❌ 几百行，改一处怕碰坏别处 |
| 一个接口一个类 | ❌ 类爆炸，没必要 |

**完整 URL 怎么来的**：类上的 `@RequestMapping("/api/tracks")` + 方法上的 `@GetMapping("/{id}")`
= `GET /api/tracks/{id}`。类上不写 `@RequestMapping` 也行，方法上的路径就是完整路径。

**唯一会让启动失败的**：两个方法映射了**同一个 HTTP 方法 + 同一个路径**，
启动时直接报 `Ambiguous mapping`，起不来。

#### 通用控制器写完之后，要改吗？

**不用改，也不用删，留着就行。**

| 情况 | 怎么做 |
|---|---|
| 它只占了 `/hello` 这类练习路径 | 留着，无害（启动多几毫秒而已） |
| 它占了你真正想用的路径（比如 `/`） | 改它的路径，或者删掉 |
| 项目要"干净" | 可以删，删了不影响其它控制器 |
| 想加新接口 | **新建一个控制器**，不要往通用那个里加 |

一句话：**通用控制器当"探针"留着，业务接口另起炉灶。**

#### 报错对照表

| 你看到的 | 真正的原因 | 一句话修法 |
|---|---|---|
| `找不到符号: 类 RestController` | 没 import | 加 `import org.springframework.web.bind.annotation.RestController;` |
| `找不到符号: 类 GetMapping` | 没 import | 加 `import org.springframework.web.bind.annotation.GetMapping;` |
| `找不到符号: 类 Controller` | 没 import（而且多半不该用它） | 见下面"@Controller 还是 @RestController" |
| 启动成功，访问 404 | 新类不在启动类包或子包下 | 把文件挪进 `io.tonika` 或其子包 |
| `Circular view path [...]` / `Error resolving template [...]` / 404 | 用了 `@Controller` 返回视图名（如 `"index"`），但没装模板引擎 | 改 `@RestController`，直接返回字符串 |
| `Port 8080 was already in use` | 上一个进程没退 | `lsof -ti:8080 \| xargs kill`，再查一次确认无输出 |
| `Could not resolve 4.2.0.RELEASE` | parent 版本号是 Initializr 的 id | 改成 `4.2.0` |
| `404` 但路径没错 | 类加了 `@RestController` 却写在测试目录 | 放到 `src/main/java` 下 |

#### `@Controller` 还是 `@RestController`

| 注解 | 返回值是什么 | 需要额外什么 | 什么时候用 |
|---|---|---|---|
| `@Controller` | **视图名**（如 `"index"`） | 模板引擎 + `templates/index.html` | 服务端渲染页面 |
| `@RestController` | **响应体**（字符串 / JSON） | 什么都不用加 | 前后端分离、写 API |

**前后端分离的项目，一律用 `@RestController`。** 本项目就是这种。

#### 一条检查顺序（以后卡住就按这个走）

```text
能否启动？ ──否──► 看日志第一段 ERROR，多半是依赖/端口/版本号
   │是
   ▼
访问是否 404？ ──是──► 类放对包了吗？有没有 @RestController？
   │否
   ▼
路径对不对？ ──否──► 类上的 @RequestMapping + 方法上的 @GetMapping 拼起来才是完整 URL
   │是
   ▼
返回内容不对？ ──► 看方法返回类型，以及有没有被全局异常处理吞掉
```

---

## 4. 往原始工程里加代码（3 个文件）

> **创建顺序**：`ApiResponse` → `PingController` → `PingControllerTest`。按这个顺序建，中间不会报"找不到符号"。

> 下面代码里的注释是为了讲解。你自己敲的时候，留关键几行注释就行，不用抄全。

> 如果你现在只想"先看到服务器回一句话"，先按 **§3.6** 走一遍（新建一个 HelloController 就够），
> 再回来加这里的三个文件。

新建目录：

```bash
mkdir -p src/main/java/io/tonika/web
mkdir -p src/test/java/io/tonika/web
```

先别急着抄代码——这三个文件各自是干什么的，先对上号：

| 文件 | 角色 | 谁调用它 | 以后怎么用 |
|---|---|---|---|
| `web/ApiResponse.java` | **统一响应外壳**：定义所有接口返回的 JSON 长什么样 | 每个 Controller 的返回值都包它 | 加错误码/分页字段只改这里；前端 `client.js` 有它的镜像 |
| `web/PingController.java` | **控制器**：URL 入口，接请求 → 调服务 → 包响应 | 浏览器（经代理）→ Spring → 这个类 | 加新接口时新建 `XxxController`，别往这个类里堆 |
| `PingControllerTest.java` | **契约测试**：只验证 URL 和 JSON 结构，不起整机、不连库 | `./mvnw test` 自动跑 | 每加一个接口就配一个测试类 |

### 4.1 `src/main/java/io/tonika/web/ApiResponse.java`

```java
package io.tonika.web;

/**
 * 全站统一响应体。code == 0 表示成功。
 * 前端 api/client.js 按这个约定判断成功与否，改这里必须同步改前端。
 */
public record ApiResponse<T>(int code, String message, T data) {
    // record：Java 16+ 的数据类语法糖
    //   → 自动生成「全参构造器 + 访问器(code()/message()/data()) + equals/hashCode/toString」
    // <T>：类级泛型，data 可以是任何类型，用的时候才指定，如 ApiResponse<PingResult>

    public static <T> ApiResponse<T> ok(T data) {
        // static  → 不用 new，直接 ApiResponse.ok(...)
        // <T>     → 方法级泛型，由传入的实参推导出来
        return new ApiResponse<>(0, "ok", data);   // code=0 是约定俗成的"成功"
    }

    public static <T> ApiResponse<T> fail(int code, String message) {
        return new ApiResponse<>(code, message, null);   // 失败时 data 给 null
    }
}
```

> **动手试试**：在 `PingController.ping()` 里临时加一行
> `System.out.println(ApiResponse.ok("测试"));`
> 重启后访问接口，终端会打出 `{code, message, data}` 的样子——这就是 record 自动生成的 `toString()`，
> 能直接看到"壳"里到底装了什么。

**这个文件是什么角色**

后端的**返回格式契约**——所有接口都返回 `ApiResponse<X>`，前端才能用一套逻辑判断成功/失败。
它不是工具类，也不是实体，而是接口设计的约定。

**以后怎么用**

```java
@GetMapping("/songs")
public ApiResponse<List<Song>> list() {
    return ApiResponse.ok(songService.list());   // 成功
}
// 失败：抛异常，由全局异常处理器统一转成 ApiResponse.fail(...)（P3 加）
```

**改它之前先看前端**：`frontend/src/api/client.js` 里按 `body.code` 和 `body.data` 解包，
字段一动两边都得改，否则前端解析会静默失败。

### 4.2 `src/main/java/io/tonika/web/PingController.java`

> **前置**：需先创建好 `ApiResponse.java`（§4.1），否则编译报 `找不到符号: 类 ApiResponse`。

```java
package io.tonika.web;

import java.time.OffsetDateTime;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController                  // 返回值直接序列化成 JSON（不是视图名）
@RequestMapping("/api")          // 类级前缀：这个类里所有方法的 URL 都加 /api
public class PingController {

    @GetMapping("/ping")         // 拼上前缀 → GET /api/ping
    public ApiResponse<PingResult> ping() {          // 返回"装着 PingResult 的统一壳"
        return ApiResponse.ok(                       // 调静态工厂造壳，不用 new ApiResponse
                new PingResult(                      // record 自动生成的全参构造器
                        "up",                        // status
                        OffsetDateTime.now().toString(),   // 当前时间对象 → ISO-8601 字符串
                        "0.0.1"                      // version
                ));
    }

    public record PingResult(String status, String time, String version) {
        // record：三个字段 → 自动生成构造器 + 访问器 status() / time() / version()
    }
}
```

> **动手试试**：把 `"0.0.1"` 改成 `"9.9.9"`，重启后 `curl localhost:8080/api/ping`，
> 看响应里的 `version` 变没变。这就是"改代码 → 重启 → 验证"的最小闭环。

**这个文件是什么角色**

Controller = **URL 入口层**。只做三件事：接参数、调服务、包响应。业务逻辑一律不写在这里。

**谁调用它**

浏览器 → Vite 代理 → Spring 的 DispatcherServlet → 这个方法。链路里任何一环配错，都会 404/500。

**以后怎么用**

- 加接口：新建 `TrackController` / `SongController`，**一个 Controller 管一类资源**，别往 `PingController` 里堆。
- 这个类只保留 `ping`，它是"链路探针"，留着别删。
- 参数校验用 `@Valid`；返回值永远包 `ApiResponse`。

### 4.3 `src/test/java/io/tonika/web/PingControllerTest.java`

> **前置**：需先创建好 `PingController.java`（§4.2），否则测试类找不到 `PingController.class`。

```java
package io.tonika.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(PingController.class)     // 只加载 Web 层：不起整机、不连数据库
class PingControllerTest {

    @Autowired
    private MockMvc mvc;              // Spring 注入：模拟浏览器发请求的工具，不用 new

    @Test                             // JUnit 5 的标记：下面是一个测试用例
    void pingReturnsUnifiedResponse() throws Exception {
        mvc.perform(get("/api/ping"))                          // 构造并执行 GET /api/ping
                .andExpect(status().isOk())                    // 断言 HTTP 200
                .andExpect(jsonPath("$.code").value(0))        // 断言 JSON 根下 code == 0
                .andExpect(jsonPath("$.data.status").value("up"));   // 断言 data.status == "up"
    }
}
```

> **动手试试**：把第一个断言里的 `0` 改成 `1`，跑 `./mvnw test`，看它怎么红；
> 改回来再跑，绿。这是理解"测试在保护接口契约"最快的方式。

**这个文件是什么角色**

**契约测试**：不启动整机、不连数据库，只验证"这个 URL 返回的 JSON 结构对不对"。
它保护的是接口契约——谁把 `code` 改成 `status`，测试立刻红。

**以后怎么用**

- 每加一个接口就配一个 `@WebMvcTest` 测试类（一个 Controller 一个）。
- 跑：`./mvnw test`，报告在 `target/surefire-reports/`。
- 注意包名：`org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest`（SB4 改过）。

### 4.4 验证

```bash
cd backend
./mvnw test                 # 2 个测试类都要绿
./mvnw spring-boot:run      # 另一个终端跑
curl localhost:8080/api/ping
```

期望输出：

```json
{"code":0,"message":"ok","data":{"status":"up","time":"2026-12-04T17:33:10+08:00","version":"0.0.1"}}
```

**验证点**：`code` 是 0、`status` 是 up。到这里后端骨架就成了。

---

## 5. 原始 Vue 工程：生成 → 启动

### 5.1 生成

> 创建（生成 + 装依赖 + 验证）的完整步骤见 **§2.2**，这里只解释参数。

```bash
cd ~/myrepo/Tonika
pnpm --config.registry=https://registry.npmmirror.com dlx create-vue@latest frontend \
  --bare --router --pinia --vitest --eslint --prettier
```

最后一个参数 `frontend` 就是新建目录名；各 flag 含义：`--bare` 不要示例代码，`--router` 路由，`--pinia` 状态管理，`--vitest` 单元测试。

> **不加 `--ts`**，所以生成的是纯 JS 项目：没有 `tsconfig*.json`、没有 `env.d.ts`，`.vue` 里写 `<script setup>` 而不是 `<script setup lang="ts">`。

> 为什么用 pnpm 而不是 `npm create`：`npm` 的缓存目录（`~/.npm`）万一有 root 拥有的文件会报 `EACCES`，
> 修它要 sudo；pnpm 有独立 store，能绕开。

### 5.2 原始目录

```text
frontend/
├── index.html            # 唯一 HTML 入口
├── vite.config.js        # 构建 + 开发服务器配置
├── vitest.config.js      # 单元测试配置
├── package.json          # 脚本和依赖
├── eslint.config.js      # 代码规范
├── src/
│   ├── main.js           # 创建 app、挂 pinia 和 router
│   ├── App.vue           # 根组件（默认只有 "You did it!"）
│   ├── router/index.js   # 路由表（默认 routes: []）
│   └── __tests__/App.spec.js
└── public/favicon.ico
```

> JS 项目**没有** `tsconfig*.json`、`env.d.ts`，也没有 `vue-tsc` 类型检查步骤。

### 5.3 启动原始工程

```bash
cd frontend
pnpm --config.registry=https://registry.npmmirror.com install
pnpm dev
```

**验证点**：打开 <http://localhost:5173>，看到 "You did it!" 页面。

---

## 6. 首页怎么改

原始工程的首页是 `src/App.vue` 里的那一段文字。改成"顶栏 + 路由出口 + 页面"三步。

> **依赖关系**：下面几节有先后（`config.js`、`api/client.js` 是 `HomeView.vue` 的依赖），
> 每节开头都标了 `前置`，看到"需先创建好 xxx"就先去那节建文件，回来再继续。

### 6.1 改 `src/App.vue`

把根组件改成壳子，真正的页面交给路由：

```vue
<script setup>
// <script setup>：组合式 API 的简写，块里的顶层变量/函数自动能在模板里用，不用 return
import { RouterView } from 'vue-router'   // 路由出口组件
</script>

<template>
  <header class="topbar">
    <strong class="brand">Tonika</strong>
    <span class="sub">拆曲 · 阶段一骨架</span>
  </header>

  <main class="page">
    <RouterView />   <!-- 当前 URL 匹配到哪个页面组件，就渲染在这里 -->
  </main>
</template>

<style>
/* 注意没有 scoped —— 这是全局样式；加了 scoped 就只作用于本组件 */
:root {
  --ink: #1f2328;    /* CSS 变量：别的组件可以 var(--ink) 直接用 */
  --muted: #6b7280;
  --line: #e5e7eb;
  --paper: #fbfaf7;
  --accent: #8b2f2f;
  font-family: -apple-system, BlinkMacSystemFont, 'PingFang SC', 'Helvetica Neue', Arial,
    sans-serif;
}

body {
  margin: 0;
  background: var(--paper);
  color: var(--ink);
}

.topbar {
  display: flex;
  align-items: baseline;
  gap: 12px;
  padding: 16px 24px;
  border-bottom: 1px solid var(--line);
}

.brand { font-size: 20px; }
.sub { color: var(--muted); font-size: 13px; }
.page { max-width: 860px; margin: 0 auto; padding: 32px 24px 64px; }
</style>
```

> **动手试试**：把 `<RouterView />` 临时删掉，页面就只剩顶栏——这直观说明"壳"和"页面"是两回事。改回来即可。

**这段改动的作用**

`App.vue` 从"一个页面"退化成**壳**：顶栏 + 一个 `<RouterView />` 占位。
以后加十个页面，这个文件都不用再改——这就是先把它拆成壳的意义。

**新增的两样东西**

- `<RouterView />`：路由出口。当前 URL 匹配到哪个组件，就渲染在哪。
- 全局 `<style>`：定义 CSS 变量（`--ink`、`--paper` 等），所有页面复用。

### 6.2 新建 `src/views/HomeView.vue`

> **前置**：需先创建好 `src/config.js`、`src/api/client.js`（内容见 §6.5）。
> 否则 Vite 报 `Failed to resolve import "@/api/client" ... Does the file exist?`

```vue
<script setup>
// 【编译期语法】<script setup> 不是运行时 API，是编译器宏。它的内容会变成组件的 setup() 函数体：
//   1) 顶层变量/函数自动对 <template> 可用，不用 return
//   2) 编译产物大致是：export default { __name: 'HomeView', setup() { ... } }
//   3) <template> 编译成渲染函数，用闭包直接读这里的变量，并自动补 .value
//   4) import 语句留在模块顶层，不会进 setup
import { ref } from 'vue'                        // ref = 创建"响应式变量"的函数
import { api } from '@/api/client'               // @ 是 src 的别名

const connState = ref('idle')                    // 响应式变量，初值 'idle'
const ping = ref(null)                           // 先放 null，请求成功后再赋对象
const errorMessage = ref('')

const fileName = ref('')                         // 选中的文件名
const fileSizeMb = ref(0)                        // 文件大小（MB）

// 注意：这是"点按钮才发请求"，不是 onMounted 自动请求。
// 好处：组件测试直接 mount 就行，不用 mock 网络。
async function checkBackend() {
  connState.value = 'loading'                    // JS 里读写 ref 必须带 .value
  errorMessage.value = ''
  try {
    ping.value = await api.ping()                // await：等请求返回
    connState.value = 'ok'
  } catch (e) {                                  // 请求失败走这里
    errorMessage.value = e instanceof Error ? e.message : '未知错误'
    connState.value = 'error'
  }
}

function onFileChange(event) {
  const file = event.target.files?.[0]           // ?. 可选链：没选文件就是 undefined
  if (!file) {
    fileName.value = ''
    fileSizeMb.value = 0
    return
  }
  fileName.value = file.name
  fileSizeMb.value = Number((file.size / 1024 / 1024).toFixed(2))
}
</script>

<template>
  <h1 class="title">阶段一骨架</h1>
  <p class="lead">
    现在这里只有两块：前后端能不能通、音频能不能选。把这两件小事验证完，再往里加分析逻辑。
  </p>

  <section class="card">
    <h2>1 · 后端连通性</h2>
    <p class="hint">前端 → Vite 代理 /api → SpringBoot 8080</p>

    <button class="btn" :disabled="connState === 'loading'" @click="checkBackend">
      <!-- :disabled 是 v-bind 简写；@click 是 v-on:click 简写 -->
      {{ connState === 'loading' ? '检测中…' : '检查后端' }}
    </button>

    <p v-if="connState === 'ok' && ping" class="ok">
      <!-- v-if：条件不满足时，元素根本不进 DOM -->
      通！后端状态 {{ ping.status }}，版本 {{ ping.version }}，服务器时间 {{ ping.time }}
    </p>
    <p v-else-if="connState === 'error'" class="err">
      不通：{{ errorMessage }}
      <span class="hint">（确认后端已在 8080 启动）</span>
    </p>
  </section>

  <section class="card">
    <h2>2 · 选择音频</h2>
    <p class="hint">阶段一 P1 只读取文件名和大小，真正的解码与分析在 P2 加。</p>

    <input type="file" accept="audio/*" @change="onFileChange" />

    <p v-if="fileName" class="ok">已选择：{{ fileName }}（{{ fileSizeMb }} MB）</p>
  </section>
</template>

<style scoped>
/* scoped：样式只作用于这个组件 */
.title { margin: 0 0 8px; font-size: 24px; }
.lead { color: var(--muted); margin: 0 0 24px; line-height: 1.7; }
.card { border: 1px solid var(--line); border-radius: 10px; background: #fff; padding: 20px 22px; margin-bottom: 18px; }
.card h2 { margin: 0 0 6px; font-size: 16px; }
.hint { color: var(--muted); font-size: 13px; margin: 0 0 14px; }
.btn { border: 1px solid var(--accent); background: var(--accent); color: #fff; border-radius: 6px; padding: 8px 16px; font-size: 14px; cursor: pointer; }
.btn:disabled { opacity: 0.6; cursor: default; }
.ok { color: #1a7f37; font-size: 14px; margin: 12px 0 0; line-height: 1.6; }
.err { color: #b42318; font-size: 14px; margin: 12px 0 0; line-height: 1.6; }
</style>
```

> **动手试试**（这是理解 `ref` 最快的方式）：在 `HomeView.vue` 的 `<script setup>` 里临时加这三行——
> `ref` 和 `connState` 在同一文件里已经有了，不用额外 import。
>
> ```js
> console.log(ref('idle'))      // 打印出来是 { value: 'idle' } 之类的一个对象
> console.log(connState)        // 同样是个对象
> console.log(connState.value)  // 才是 'idle' 本身
> ```
>
> 打开浏览器 DevTools → Console 看。你会明白：`ref` 返回的不是原始值，而是一个**带 `.value` 的包装对象**；
> 模板里写 `{{ connState }}` 时 Vue 自动取 `.value`，所以不用写 `.value`。

> ⚠️ **这三个字段名是后端定的**：`ping.status`、`ping.time`、`ping.version` 必须和后端
> `PingResult` record 的字段一致，否则页面上看到的是 `undefined`。契约表见 **§7.4**。

**这个文件是什么角色**

**页面级组件**。一个 URL 对应一个 `views/*.vue`，它负责这一页的布局和交互，可以调 `api` 发请求。

**以后怎么用**

- 加页面：新建 `views/SongsView.vue`，到 `router/index.js` 注册一行即可。
- 页面里的接口调用一律走 `@/api/client`，**不要直接 `fetch`**。
- 组件测试放 `src/__tests__/`；这里挂载不发请求（点按钮才请求），所以不用 mock fetch。

### 6.2.1 为什么 `.vue` 文件里没有 `export default`，却能 `import HomeView from ...`

这是一处很容易卡住的地方。

`.vue` 文件不是普通 JS，它由 `@vitejs/plugin-vue` 编译：

- `<script setup>` 里的代码会被整体包进组件的 `setup()`；
- 编译器在**末尾自动补上** `export default { ... }`。

所以你在 `HomeView.vue` 里只写了变量和函数，但编译后的模块**是有默认导出的**，因此：

```js
import HomeView from '@/views/HomeView.vue'   // ✅ 默认导入
```

**导出形式决定导入写法**：

| 文件 | 你看得到的写法 | 实际导出 | 导入方式 |
|---|---|---|---|
| `HomeView.vue` | 没有 `export default`（编译器补） | default | `import HomeView from '...'` |
| `config.js` | `export const config` | 具名 | `import { config } from '...'` |
| `client.js` | `export const api` | 具名 | `import { api } from '...'` |

写错会报：`The requested module ... does not provide an export named 'HomeView'`（或反过来 `default` 不存在）。

### 6.3 改 `src/router/index.js`

> **前置**：需先创建好 `src/views/HomeView.vue`（§6.2），否则 `import HomeView from ...` 报找不到文件。

原来是 `routes: []`，加上首页：

```js
import { createRouter, createWebHistory } from 'vue-router'   // 路由工厂 + History 模式
import HomeView from '@/views/HomeView.vue'                    // 首页组件

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),         // URL 里不带 #
  routes: [
    { path: '/', name: 'home', component: HomeView },          // URL → 组件
    // name 是路由名，以后可以 router.push({ name: 'home' })
  ],
})

export default router
```

> **动手试试**（不用新建文件，最小可验证）：
>
> ```js
> // 1) 顶部 import 里补上 h
> import { h } from 'vue'
>
> // 2) routes 数组里加这一条
> { path: '/test', component: { render: () => h('div', 'test page') } }
> ```
>
> 浏览器访问 `localhost:5173/test`，应看到 `test page`。验证完删掉这两行即可。
>
> ⚠️ **别写成** `component: { template: '<div>test page</div>' }`。
> Vite 默认用的是 **runtime-only** 版 Vue，它不带模板编译器；
> `.vue` 文件里的 `<template>` 是构建时被插件编译好的，而字符串模板要等到运行时才编译，
> 没人编译它。Console 会报：
> `Component provided template option but runtime compilation is not supported`。
> 这也是为什么"能写 JSX 的地方"可以塞对象，而这里只能给 `render` 函数。

**这段改动的作用**

路由表是 **URL → 组件的映射**。原来 `routes: []` 是空的，所以什么页面都渲染不出来。
加一条 `{ path: '/', component: HomeView }`，`App.vue` 里的 `<RouterView />` 才有东西可渲染。

**以后怎么用**

加页面只动这一处：

```js
{ path: '/songs', name: 'songs', component: () => import('@/views/SongsView.vue') }
```

页面多了以后用这种**懒加载**写法，首屏只加载当前页，启动更快。

### 6.4 改 `index.html`

```html
<!-- 浏览器标签页上显示的文字 -->
<title>Tonika · 拆曲</title>
```

顺手把 `<html lang="">` 改成 `<html lang="zh-CN">`。

**这段改动的作用**

`index.html` 是整个 SPA 唯一的 HTML 文件，改两处就够：
`<title>` 决定浏览器标签页显示什么；`lang="zh-CN"` 影响断行规则和字体回退（中文标点、引号）。

### 6.5 新建 `src/config.js` 和 `src/api/client.js`

> **前置**：`@` 别名要存在（create-vue 默认已在 `vite.config.js` 里配好）；没有的话 `@/config` 解析不到。

`src/config.js`：

```js
export const config = {
  apiBase: '/api',                                                   // 所有请求的统一前缀
  allowedAudioTypes: ['.mp3', '.wav', '.ogg', '.m4a', '.flac'],      // 允许的音频格式
  maxDurationSec: 480,                                               // 时长上限（秒）
}
```

> **动手试试**：在 `main.js` 顶部加一行导入，再在下面打印：
>
> ```js
> import { config } from '@/config'   // 先导入，否则报 config is not defined
> console.log(config)                 // 浏览器 Console 里能看到整个对象
> ```
>
> 验证完把这两行删掉。这招适用于任何"这个变量到底长啥样"的疑问。

`src/api/client.js`：

```js
import { config } from '@/config'

// path：接口路径，如 '/ping'（必填）
// init：这次请求的额外配置，如 method、body、headers（可选）
async function request(path, init) {
  const res = await fetch(`${config.apiBase}${path}`, {
    // 1) 拼完整 URL：'/api' + '/ping' = '/api/ping'
    ...init, // 2) 把调用方传来的配置（method / body / headers…）铺开进来
    headers: {
      'Content-Type': 'application/json', // 3) 默认声明：请求体是 JSON
      ...(init?.headers ?? {}),           // 4) 调用方也传了 headers 的话，合并进来
    },
  })

  if (!res.ok) {                          // 5) res.ok = 状态码是否在 200-299
    throw new Error(`请求失败：HTTP ${res.status}`)
  }

  const body = await res.json()           // 6) 读响应体并解析成对象
  if (body.code !== 0) {                  // 7) 业务判断：后端约定 code=0 才成功
    throw new Error(body.message || '业务错误')
  }
  return body.data                        // 8) 只把 data 交给页面
}

export const api = {
  ping: () => request('/ping'),           // 一个方法 = 一个接口
}
```

下面逐块讲。这一段是整个前端最容易懵的地方，值得多花十分钟。

> ⚠️ **`body.code` 和 `body.data` 不是前端随便定的**：它们是后端 `ApiResponse` 的字段名。
> 后端加了字段、改了名字，这里必须同步。契约表见 **§7.4**。

#### `fetch` 是什么

浏览器**自带**的发 HTTP 请求的函数，不用装任何库。最短用法：

```js
const res = await fetch('/api/ping')
```

- `fetch(...)` 返回一个 **Promise**，所以要 `await`（或 `.then`）。
- `await` 拿到的是 **Response 对象**，它**不是**数据本身——只代表"服务器回了响应头"。
- 想要数据，还得再读一次 body：`const data = await res.json()`。

**打个比方**：`fetch` 是"下单并等到商家回话"，`res` 是"商家说：成功了"；`res.json()` 才是"把餐盒打开，拿出里面的东西"。

#### `init` 是什么

它是 `fetch(url, init)` 的第二个参数：**这次请求的配置对象**，可选。不传就用默认的 GET。

```js
// ① 不传 init：GET
await fetch('/api/ping')

// ② 传 init：POST，带 JSON body
await fetch('/api/songs', {
  method: 'POST',
  body: JSON.stringify({ title: '晴天' }),
  headers: { 'Content-Type': 'application/json' },
})
```

我们在 `request(path, init)` 里把它做成形参，就是为了**让调用方按需覆盖**：

| 调用方式 | 传进来的 `init` |
|---|---|
| `request('/ping')` | `undefined`（走默认 GET） |
| `request('/songs', { method: 'POST', body: ... })` | 那个对象 |

#### `...init` 在干什么

`...` 是**展开运算符**：把一个对象的字段铺平，塞进另一个对象。

```js
const init = { method: 'POST', body: '{"a":1}' }

{ ...init, headers: { 'Content-Type': 'application/json' } }
// 等价于
{ method: 'POST', body: '{"a":1}', headers: { 'Content-Type': 'application/json' } }
```

**顺序决定谁覆盖谁**：后写的覆盖先写的。所以 `...init` 在前、`headers` 在后——默认头一定存在，调用方的其它头再合并进来。

> `init` 是 `undefined` 时，`...undefined` 是合法的，什么都展开不出来，所以 `request('/ping')` 不会报错。

#### `headers` 在干什么

请求头是"随请求一起发出去的说明"，服务器靠它判断这次请求怎么处理。这里出现两类：

| 头部 | 作用 |
|---|---|
| `Content-Type: application/json` | 告诉服务器"我发的 body 是 JSON"（不是表单、不是纯文本） |
| 自定义头（以后的 `Authorization`、`X-Token`） | 携带登录凭证之类 |

```js
...(init?.headers ?? {})
```

- `init?.headers`：`init` 存在才去取 `.headers`；不存在就得到 `undefined`。这就是**可选链**，避免 `Cannot read properties of undefined`。
- `?? {}`：左边是 `undefined`/`null` 时用空对象兜底，这就是**空值合并**。
- 最后 `...` 展开，把调用方的头合并进默认头。

#### 两道关卡有什么区别

```js
if (!res.ok) { ... }        // HTTP 层
if (body.code !== 0) { ... } // 业务层
```

| 判断 | 关的是什么 | 典型情况 |
|---|---|---|
| `!res.ok` | 服务器有没有正常返回 | 404 路径写错、500 后端崩了、401 没登录 |
| `body.code !== 0` | 返回了，但业务上算不算成功 | HTTP 200 + `{"code":1001,"message":"文件太大"}` |

两个都得判，少一个页面就会拿到不该拿的数据。

#### 完整走一遍

```js
api.ping()
// ↓
request('/ping')                                  // init = undefined
// ↓
fetch('/api/ping', {
  headers: { 'Content-Type': 'application/json' },  // 没东西可展开，只剩默认头
})
// ↓ 后端返回：{"code":0,"message":"ok","data":{"status":"up","time":"...","version":"0.0.1"}}
res.ok === true        // 过第 1 关
body.code === 0        // 过第 2 关
return body.data       // → { status: 'up', time: '...', version: '0.0.1' }
```

> **动手试试**：浏览器 Console 里跑
> `fetch('/api/ping').then(r => r.json()).then(console.log)`
> 你看到的是完整外壳 `{code, message, data}`；而页面里 `ping.value` 只有 `data`——
> 差的这两层就是 `request()` 帮你剥掉的。

**这两个文件各是什么角色**

| 文件 | 角色 | 以后怎么用 |
|---|---|---|
| `src/config.js` | **配置中心**：API 前缀、允许的音频格式、时长上限 | 加新配置只写这里，不要在组件里散写字符串 |
| `src/api/client.js` | **唯一的请求入口**（前端版的"网关"） | 加接口 = 在这里加一个方法；组件只调 `api.xxx()` |

**它们怎么协作**：`client.js` 从 `config.js` 取 `apiBase`，拼成 `/api/ping` 交给 fetch；
响应按 `{ code, message, data }` 的形状解包，`code !== 0` 就抛错。所以页面里只需要 `await api.ping()`，
不用关心 URL 前缀和响应壳。

**以后加一个接口的完整动作**（3 步）：

1. 先约定返回形状（写在注释里）：`// [{ id, title }]`
2. `client.js` 的 `api` 对象里加一行：`listSongs: () => request('/songs')`
3. 页面里用：`const songs = await api.listSongs()`

**为什么要封装**：以后加 token、加统一 401 跳登录，只改这一个文件。

### 6.6 删掉原始示例

```bash
rm -f src/__tests__/App.spec.js   # 它断言 "You did it!"，改了 App 必然失败
rm -f src/stores/counter.js       # --pinia 带的示例 store，暂时不用
```

再补一个页面测试 `src/__tests__/HomeView.spec.js`：

```js
// vitest 提供测试三件套：describe 分组、it 单条用例、expect 断言
import { describe, it, expect } from 'vitest'
// @vue/test-utils 提供 mount：把组件渲染到内存里的一个临时 DOM
import { mount } from '@vue/test-utils'
// 被测组件：.vue 文件编译后是一个组件对象（见 §6.2.1）
import HomeView from '@/views/HomeView.vue'

describe('HomeView', () => {              // 第一参 = 这组测试的名字，会打印在测试报告里
  it('渲染出两块骨架区域', () => {         // 第一参 = 用例描述；第二个参数 = 真正执行的函数
    // mount(组件定义) 会立刻渲染组件，返回 wrapper（测试用的包装对象）
    const wrapper = mount(HomeView)

    // wrapper.text()：取渲染结果的纯文本；toContain：断言"包含"，不要求完全相等
    expect(wrapper.text()).toContain('后端连通性')
    expect(wrapper.text()).toContain('选择音频')
  })
})
```

#### `wrapper` 是什么

`mount(HomeView)` 的返回值，是 `@vue/test-utils` 的 **VueWrapper 对象**。
它**不是**组件本身，也**不是** DOM 元素，而是一个包装器：里面装着渲染结果，外加一堆查询/操作方法。

| wrapper 上的东西 | 是什么 |
|---|---|
| `wrapper.vm` | 组件实例，能读到 `connState` 等响应式状态 |
| `wrapper.element` | 渲染出的根 DOM 元素 |
| `wrapper.text()` | 取整棵渲染树的纯文本 |
| `wrapper.html()` | 取渲染出的 HTML 字符串 |
| `wrapper.find('button')` | 查找子元素，返回新的 wrapper |
| `wrapper.trigger('click')` | 触发事件（测交互用） |

#### `text()` 是谁的方法

**是 wrapper 的方法**——不是 HomeView 的方法，也不是原生 DOM 的方法。

| 写法 | 存在吗 | 说明 |
|---|---|---|
| `wrapper.text()` | ✅ | `@vue/test-utils` 提供，底层读的是 `element.textContent` |
| `HomeView.text()` | ❌ | 组件定义上没有这个方法 |
| `element.textContent` | ✅ | 原生 DOM API，`wrapper.text()` 底层用的就是它 |

所以 `expect(wrapper.text()).toContain('后端连通性')` 读作：
**"断言渲染出来的文字里包含『后端连通性』"**。

#### 为什么这样测就够

- 不需要浏览器、不需要后端：`mount` 只在内存里渲染。
- `HomeView` 是"点按钮才发请求"，挂载时不打网络，所以不用 mock fetch。
- 它保护的是**页面结构**：谁把"后端连通性"那一块删了，这条测试立刻红。

要跑它：

```bash
cd frontend && pnpm exec vitest run
```

---

## 7. 前后端怎么打通

### 7.1 改 `vite.config.js`，加代理

```js
export default defineConfig({
  plugins: [vue(), vueDevTools()],
  resolve: {
    alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) },   // @ → src
  },
  server: {
    port: 5173,                                    // 开发服务器端口
    proxy: {
      '/api': {                                    // 凡是 /api 开头的请求
        target: 'http://localhost:8080',           // 转给后端
        changeOrigin: true,                        // 转发时改 Host 头，避免后端来源校验失败
      },
    },
  },
})
```

> **动手试试**：把 `target` 改成 `http://localhost:8081`（没人监听），页面点"检查后端"会报
> `Failed to fetch`——这证明请求确实是经过代理转发出去的，不是浏览器直接打 8080。

### 7.2 为什么用代理而不是后端开 CORS

| 方案 | 代价 |
|---|---|
| 后端开 CORS | 要维护一份允许来源清单，等于对"所有来源"开口子；生产还得再配一遍 |
| **Vite 代理** | 只在开发期存在；前端代码永远只写 `/api/...`；生产用 Nginx 做同样的转发，前端一行不用改 |

**结论**：开发期用代理，生产用 Nginx 反代，后端永远不需要知道前端在哪。

### 7.3 验证

三个终端：

```bash
# 1
brew services start mysql@8.4

# 2
cd backend && ./mvnw spring-boot:run

# 3
cd frontend && pnpm dev
```

```bash
curl localhost:8080/api/ping    # 直连后端
curl localhost:5173/api/ping    # 经代理，内容相同 → 打通了
```

打开 <http://localhost:5173>，点"检查后端"，出现绿色文字即为成功。

### 7.4 前后端契约一览（改一边必须改另一边）

前端能跑通，靠的是一组**隐式约定**。任何一条对不上，症状都不一样，而且报错位置常常在"看起来没问题"的那一边。

| 契约 | 前端在哪 | 后端在哪 | 对不上的症状 |
|---|---|---|---|
| URL 前缀 `/api` | `src/config.js` 的 `apiBase` | `PingController` 上的 `@RequestMapping("/api")` | 404 |
| 端口 `8080` | `vite.config.js` 的 `proxy.target` | `application.properties` 的 `server.port` | 502 / `ECONNREFUSED` |
| 响应外壳 `{ code, message, data }` | `api/client.js` 里的 `body.code`、`body.data` | `ApiResponse.java` | 前端抛"业务错误"，或拿到 `undefined` |
| 成功码 `0` | `body.code !== 0` | `ApiResponse.ok()` 里写死的 `0` | 所有请求都被当成失败 |
| `ping` 的返回字段 | `HomeView.vue` 的 `ping.status / time / version` | `PingResult` record 的三个字段 | 页面显示空白或 `undefined` |
| 音频格式与时长上限 | `config.js` 的 `allowedAudioTypes` / `maxDurationSec` | P1 之后要加的后端校验 | 前端放行、后端 400 |

**记住一句**：前端里写死的每个字符串（`/api`、`8080`、`code`、`data`、`status`），背后都对应一个后端文件。改之前先想清楚另一边是谁。

**最快的自查**：直接看后端真实返回，别猜。

```bash
curl localhost:8080/api/ping
```

返回什么字段，前端就只能用那些字段。

---

## 8. 数据库怎么起、什么时候接

### 8.1 起 MySQL（一次即可，之后开机自启）

```bash
brew install mysql@8.4
brew services start mysql@8.4
```

### 8.2 验证 + 建库

```bash
mysql -u root -e "select version();"          # 8.4.x
mysql -u root -e "CREATE DATABASE IF NOT EXISTS tonika DEFAULT CHARSET utf8mb4 COLLATE utf8mb4_unicode_ci;"
mysql -u root -e "show databases;"            # 看到 tonika
```

### 8.3 现在不接，P3 再接

骨架阶段后端**不连数据库**。到 P3 需要存分析结果时，才在 `pom.xml` 加：

```xml
<!-- SQL 驱动：让 JVM 能跟 MySQL 说话；runtime 表示编译期不需要它 -->
<dependency>
  <groupId>com.mysql</groupId>
  <artifactId>mysql-connector-j</artifactId>
  <scope>runtime</scope>
</dependency>

<!-- ORM starter：把 MyBatis-Plus 自动装配进 Spring，提供 BaseMapper 等 -->
<!-- 注意：普通的 mybatis-plus-boot-starter 是给 Spring Boot 2/3 的，SB4 必须用这个 boot4 版本 -->
<dependency>
  <groupId>com.baomidou</groupId>
  <artifactId>mybatis-plus-spring-boot4-starter</artifactId>
  <version>3.5.19</version>
</dependency>
```

> ⚠️ 这里有个真实坑：MyBatis-Plus 的 `mybatis-plus-boot-starter` 是给 Spring Boot 2/3 的，
> **在 Spring Boot 4 上必须用 `mybatis-plus-spring-boot4-starter`**（3.5.19 已验证存在且可下载）。

再在 `application.properties` 加：

```properties
# jdbc:mysql://主机:端口/库名?字符集&时区
spring.datasource.url=jdbc:mysql://localhost:3306/tonika?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai
spring.datasource.username=root          # Homebrew 安装的 MySQL 默认是 root
spring.datasource.password=              # 默认没有密码，所以留空
spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver
```

连不上时的排查顺序：`mysql -u root` 能进吗 → 3306 通吗（`nc -zv localhost 3306`）→ 库名对吗 → 密码空对吗。

---

## 9. 三条服务速查

| 动作 | 命令 | 验证 |
|---|---|---|
| 起 MySQL | `brew services start mysql@8.4` | `mysql -u root -e "select 1;"` |
| 停 MySQL | `brew services stop mysql@8.4` | `brew services list` |
| 起后端 | `cd backend && ./mvnw spring-boot:run` | `curl localhost:8080/api/ping` |
| 起前端 | `cd frontend && pnpm dev` | 打开 <http://localhost:5173> |
| 后端测试 | `cd backend && ./mvnw test` | `Tests run: ... Failures: 0` |
| 前端测试 | `cd frontend && pnpm exec vitest run` | `Tests 1 passed` |
| 前端构建 | `cd frontend && pnpm build` | `✓ built in ...` |
| 看端口占用 | `lsof -nP -iTCP:8080 -sTCP:LISTEN` | 有 PID 说明被占 |
| 释放端口 | `lsof -ti:8080 \| xargs kill` | 再查一次，**无输出**才算释放 |

---

## 10. 骨架和原始工程的差别：目录 → 文件 → 为什么

### 10.1 一句话总结

- **原始工程**：能启动，但访问任何 URL 都是 404——因为它只有入口类，没有任何业务代码。
- **骨架**：在这之上接通了**一条链路**：浏览器 → Vite 代理 → 控制器 → 统一响应 → 页面显示。

**所有改动都只服务于这一条链路**，没有一处是"顺手加的"，也没有一处是为了好看。

### 10.2 后端：目录对比

**原始（start.spring.io 生成，什么都没改）**

```text
backend/
├── mvnw                                  # Maven Wrapper
├── mvnw.cmd
├── .mvn/wrapper/maven-wrapper.properties
├── pom.xml                               # 构建文件
├── .gitignore
├── .gitattributes
├── HELP.md                               # 自动生成的文档链接
└── src/
    ├── main/
    │   ├── java/io/tonika/TonikaApplication.java        # 入口类
    │   └── resources/
    │       ├── application.properties                   # 配置
    │       ├── static/                                  # 空
    │       └── templates/                               # 空
    └── test/
        └── java/io/tonika/TonikaApplicationTests.java   # 空的 contextLoads
```

**骨架（在原始之上改了 2 个文件、加了 3 个文件）**

```text
backend/
├── mvnw                                  ← 不动
├── mvnw.cmd                              ← 不动
├── .mvn/wrapper/maven-wrapper.properties ← 不动
├── pom.xml                               ← 改 1 行（版本号）
├── .gitignore                            ← 不动
├── .gitattributes                        ← 不动
├── HELP.md                               ← 不动（想删可以删）
└── src/
    ├── main/
    │   ├── java/io/tonika/
    │   │   ├── TonikaApplication.java    ← 不动
    │   │   └── web/                      ← 新增包
    │   │       ├── ApiResponse.java      ← 新增
    │   │       └── PingController.java   ← 新增
    │   └── resources/
    │       ├── application.properties    ← 改（加端口、日志级别）
    │       ├── static/                   ← 不动
    │       └── templates/                ← 不动
    └── test/java/io/tonika/
        ├── TonikaApplicationTests.java   ← 不动
        └── web/PingControllerTest.java   ← 新增
```

一句话记法：**后端只多了一个 `web/` 包，其它全是官方原样。**

### 10.3 后端：每个文件改了什么、为什么、怎么改

> 每个文件的**角色、谁调用它、以后怎么用**，见 §4。

| 文件 | 动作 | 具体改动 | 为什么（目的） |
|---|---|---|---|
| `pom.xml` | **改 1 行** | `<version>4.2.0.RELEASE</version>` → `4.2.0` | 前者在 Maven 中央仓库不存在（404），不改就构建失败 |
| `web/ApiResponse.java` | 新增 | 定义 `{code, message, data}` | 前后端约定一个固定外壳：前端只判断 `code === 0`，不用每个接口写一套错误处理 |
| `web/PingController.java` | 新增 | `GET /api/ping` | 最小可运行单元：它通了，说明依赖、包扫描、Tomcat、JSON 序列化全对 |
| `test/.../PingControllerTest.java` | 新增 | `@WebMvcTest` 断言 `code=0` | 把接口契约钉住，谁改坏了测试先红，不用等前端发现 |
| `application.properties` | 改 2 行 | `server.port`、`logging.level.io.tonika` | 端口显式化（默认也是 8080，但写出来以后好改）；日志能看到自己的包 |
| `TonikaApplication.java` | 不动 | — | 官方的入口类本来就够用 |
| `TonikaApplicationTests.java` | 不动 | — | 官方的 `contextLoads` 能验证整个容器起得来 |
| `HELP.md`、`static/`、`templates/` | 不动 | — | 前后端分离用不上，但无害 |

**怎么改（逐步操作）**

1. 改版本号：打开 `pom.xml`，找到 `<parent>` 块，把 `4.2.0.RELEASE` 改成 `4.2.0`。
2. 建包目录：

   ```bash
   mkdir -p src/main/java/io/tonika/web
   mkdir -p src/test/java/io/tonika/web
   ```

3. 三个新文件的内容见 **§4.1 / §4.2 / §4.3**，直接照抄。
4. 改 `application.properties`，追加两行（内容见 §3.5）。
5. 验证：`./mvnw test`，两份测试报告都要绿。

> 关于 `pom.xml` 里那段 `maven-compiler-plugin` 的 `<excludes>**/.dsh-backup/**</excludes>`：
> 那是我的本地备份工具留下的，**你手敲不需要**。写了也无害，只是排除一个不存在的目录。

### 10.4 前端：目录对比

**原始（create-vue `--bare` 生成）**

```text
frontend/
├── index.html
├── vite.config.js
├── vitest.config.js
├── package.json / pnpm-lock.yaml
├── eslint.config.js / .prettierrc.json / .oxlintrc.json
├── .editorconfig / .gitattributes / .gitignore
├── public/favicon.ico
└── src/
    ├── main.js
    ├── App.vue                  # 只有 "You did it!"
    ├── router/index.js          # routes: []
    ├── stores/counter.js        # 示例 store
    └── __tests__/App.spec.js    # 断言 "You did it!"
```

**骨架（4 个新增、5 个修改、2 个删除）**

```text
frontend/
├── index.html                   ← 改：标题、lang
├── vite.config.js               ← 改：加端口 + /api 代理
├── vitest.config.js             ← 不动
├── package.json                 ← 不动
├── …配置文件                     ← 不动
└── src/
    ├── main.js                  ← 不动
    ├── App.vue                  ← 改：根组件变壳（顶栏 + RouterView）
    ├── config.js                ← 新增
    ├── api/client.js            ← 新增
    ├── views/HomeView.vue       ← 新增
    ├── router/index.js          ← 改：注册首页路由
    ├── __tests__/HomeView.spec.js ← 新增
    ├── __tests__/App.spec.js    ← 删除
    └── stores/counter.js        ← 删除
```

### 10.5 前端：每个文件改了什么、为什么、怎么改

> 每个文件的**角色、谁调用它、以后怎么用**，见 §6。

| 文件 | 动作 | 具体改动 | 为什么（目的） |
|---|---|---|---|
| `vite.config.js` | **改** | 加 `server.port=5173` 和 `/api` → `localhost:8080` 代理 | 前端只写 `/api/...`；开发期由 Vite 转发，生产期换 Nginx 同样的转发，**前端代码一行不用改**；也就不用给后端开 CORS |
| `src/api/client.js` | **新增** | `request()` + `api.ping()` | **单一请求入口**。以后加 JWT、加 401 跳登录、加 loading，只改这一个文件 |
| `src/config.js` | **新增** | API 前缀、允许格式、时长上限 | 消灭散落各处的魔法字符串；配置改动有唯一落点 |
| `src/views/HomeView.vue` | **新增** | 两块卡片 | 页面级组件。路由指向它，而不是塞进 `App.vue` |
| `src/App.vue` | **改** | 删掉 "You did it!"，改成顶栏 + `<RouterView>` + 全局样式 | 根组件只当**壳**；加第二个页面时不用再动它 |
| `src/router/index.js` | **改** | `routes: []` → 注册 `/` | 页面和 URL 解耦，以后加 `/songs`、`/lab` 只在这里加一行 |
| `index.html` | **改** | `<title>`、`lang="zh-CN"` | 标签页标题正确；语言影响断行与字体回退 |
| `src/__tests__/HomeView.spec.js` | **新增** | 断言两块区域存在 | 页面结构被改坏时立刻发现；且组件挂载不发请求，测试不用 mock 网络 |
| `src/__tests__/App.spec.js` | **删除** | — | 它断言的是 "You did it!"，改了 `App.vue` 必然失败。**留着就是一条永远红的测试** |
| `src/stores/counter.js` | **删除** | — | Pinia 的示例 store，和业务无关，留着会误导"是不是必须这么写" |
| `README.md` | **重写** | 项目说明 | 换台机器/换人接手，五分钟内能跑起来 |

**怎么改（逐步操作）**

1. 改 `vite.config.js`：在 `defineConfig({...})` 里加 `server` 段（内容见 §7.1）。
2. 新建 `src/config.js`、`src/api/client.js`、`src/views/HomeView.vue`（内容见 §6.5、§6.2）。
3. 改 `src/App.vue`、`src/router/index.js`（内容见 §6.1、§6.3）。
4. 删掉两个示例文件：

   ```bash
   rm -f src/__tests__/App.spec.js src/stores/counter.js
   ```

5. 验证：`pnpm build` 通过、`pnpm exec vitest run` 绿、`pnpm dev` 打开页面点按钮变绿。

### 10.6 三个"为什么不那样改"

骨架里每一个选择都有被否掉的替代方案，写在这里免得你以后自己走回头路：

| 选择 | 常见替代方案 | 为什么没选 |
|---|---|---|
| `src/api/client.js` 单一入口 | 每个页面直接 `fetch('/api/xxx')` | 一开始省事，等要加 token / 统一 401 / 统一错误提示时，得改十几个文件 |
| 后端统一响应壳 `{code,message,data}` | 每个接口返回裸对象，HTTP 状态码表意 | 裸对象要靠 `res.ok` + 字段判断两套逻辑；统一壳只判断 `code`，前端只写一处 |
| Vite 代理 | 后端加 `@CrossOrigin` / 配 CORS | CORS 是给"所有来源"开口子，生产还得再配一遍；代理只在开发期存在，生产用 Nginx 反代，零代码改动 |

### 10.7 以后加功能，要动哪几个文件

记住这三条套路，就不会每次都不知道从哪下手：

**① 加一个后端接口**（比如 `POST /api/tracks/analyze`）

| 步骤 | 文件 |
|---|---|
| 1 | `web/TrackController.java`（新建） |
| 2 | 复杂逻辑放 `service/`，别写在 Controller 里 |
| 3 | `src/api/client.js` 加一个方法 |
| 4 | 页面里调 `api.analyze(...)` |

**② 加一个前端页面**（比如 `/songs`）

| 步骤 | 文件 |
|---|---|
| 1 | `src/views/SongsView.vue`（新建） |
| 2 | `src/router/index.js` 注册 `{ path: '/songs', component: SongsView }` |
| 3 | 需要入口链接就在 `App.vue` 顶栏加 |
| 4 | `src/__tests__/SongsView.spec.js`（新建） |

**③ 接数据库**（P3 才做）

| 步骤 | 文件 |
|---|---|
| 1 | `pom.xml` 加驱动 + `mybatis-plus-spring-boot4-starter` |
| 2 | `application.properties` 加四件套 |
| 3 | `src/main/resources/db/migration/V1__init.sql`（Flyway） |
| 4 | `entity/` + `mapper/` |
| 5 | Controller 调 Service，**别让 SQL 直接出现在 Controller 里** |

### 10.8 自查清单

对着打勾，全中说明你的骨架和这份文档一致：

- [ ] `backend/` 下有 `mvnw`、`pom.xml`、`src`，且 `pom.xml` 的 parent 版本是 `4.2.0`
- [ ] `src/main/java/io/tonika/web/` 下有 `ApiResponse.java`、`PingController.java`
- [ ] `./mvnw test` 两份报告全绿（含 `PingControllerTest`）
- [ ] `curl localhost:8080/api/ping` 返回 `"code":0`
- [ ] `frontend/src/` 下有 `config.js`、`api/client.js`、`views/HomeView.vue`
- [ ] `src/__tests__/App.spec.js` 和 `src/stores/counter.js` 已删除
- [ ] `pnpm build` 通过、`pnpm exec vitest run` 绿
- [ ] `curl localhost:5173/api/ping` 与直连 8080 返回一致
- [ ] 浏览器打开 5173，点「检查后端」变绿

---

## 11. 常见问题

| 现象 | 原因 | 解决 |
|---|---|---|
| `Could not resolve 4.2.0.RELEASE` | 版本号是 Initializr 的 id 不是 Maven 版本 | 改成 `4.2.0` |
| `程序包 ...test.autoconfigure.web.servlet 不存在` | Spring Boot 4 移了 `@WebMvcTest` 的包 | 换成 `org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest` |
| `JAVA_HOME not defined` | 新终端没加载 `.zshrc` | `source ~/.zshrc` 或重开终端 |
| `Port 8080 was already in use` | 上一个后端进程还活着：另一个终端、IDEA 里跑的、或上次 Ctrl+C 没杀干净 | ① `lsof -nP -iTCP:8080 -sTCP:LISTEN` 看是不是有 PID ② `lsof -ti:8080 \| xargs kill` ③ 再查一次，**无输出**才算释放 ④ 重跑 `./mvnw spring-boot:run` |
| `kill` 了但还是 8080 被占 | `mvnw` 是包装脚本，真正监听的是它拉起的 `java` 子进程 | 直接按端口杀：`lsof -ti:8080 \| xargs kill -9` |
| 前端点按钮报 `Failed to fetch` | 后端没起 / 代理 target 错 | 先 `curl localhost:8080/api/ping` |
| 前端点按钮报 `HTTP 500` | 后端抛异常 | 看后端终端日志 |
| `npm error EACCES ... _cacache` | `~/.npm` 有 root 文件 | 用 pnpm；或 `sudo chown -R 501:20 ~/.npm` |
| `start.spring.io` 下载失败 | IPv6 路由被重置 | curl 加 `-4` |
| `brew install` 卡住 | 卡在自动更新 git fetch | `HOMEBREW_NO_AUTO_UPDATE=1 brew install ...` |
| `mvnw: command not found` | 不在 `backend/` 目录 | `cd backend` |
| `Failed to resolve import "@/api/client"` | 文件还不存在：`src/api/client.js` 没建；或者 `@` 别名丢了 | 先按 §6.5 建 `src/config.js` + `src/api/client.js`；若文件已存在，检查 `vite.config.js` 里的 `resolve.alias` 有没有 `'@'` |
| 页面能请求成功，但显示 `undefined` | 前端字段名和后端返回的对不上 | 用 `curl` 看真实字段，对照 §7.4 的契约表 |
| `unzip: cannot find or open ~/Downloads/xxx.zip` | 文件没下载成功，或文件名跟命令里写的对不上 | `ls -lt ~/Downloads/*.zip` 看真实文件名；一个都没有就改用 §2.1 方式 A 的 curl |
| "我在 IDEA 里点一点就建好了，为什么还要 curl？" | 两者做的是同一件事，都是调 start.spring.io | 用 IDEA 向导就行（§2.1 方式 A）；curl 只是无 GUI / 要可复现时的写法 |
| "能不能先下好依赖再建工程？" | 顺序反了：依赖清单写在 pom 里，没有 pom 就不知道下什么 | 先建工程 → 第一次 `./mvnw` 自动下依赖到 `~/.m2/repository`（约 150 MB） |
| "能不能完全不联网建工程？" | 骨架（15 KB 文本）可以手写，但依赖必须有一次来源 | 要么联网下第一次，要么把别人机器上的 `~/.m2/repository` 拷过来，之后 `./mvnw -o` 离线构建 |

---

## 12. 下一步

骨架通了以后，按 [PLAN.md](PLAN.md) 的 P1 → P8 往下走。
下一个文件是 `frontend/src/workers/chroma.worker.js`（P2 的音频特征提取）。
加接口时只改两处：后端新建 `web/XxxController.java`，前端 `api/client.js` 加一个方法。
