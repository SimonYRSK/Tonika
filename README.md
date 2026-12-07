# Tonika · 拆曲

> 丢一首歌进去，它告诉你：**这是什么调、走了什么和弦、该怎么改编、即兴弹什么。**

当前状态：**骨架已就绪**（前后端能通、能选音频，还没有分析逻辑）。

## 技术栈实况

| 层 | 实际用的 | 版本 |
|---|---|---|
| 前端 | Vue 3 + TypeScript + Vite | 3.5.42 / 8.4.1 |
| 后端 | **Spring Boot（官方 start.spring.io 工程）** | **4.2.0** |
| 构建 | Maven Wrapper | 3.10.2 |
| JDK | Temurin/Homebrew OpenJDK | 21.0.13.1 |
| 数据库 | MySQL（Homebrew，已建库 `tonika`） | 8.4.13 |

> 后端不是手搓的：pom、入口类、测试类都来自 <https://start.spring.io> 的生成结果。
> 官方生成器现在只提供 4.x（3.5 已不在列表），所以用 4.2.0。

## 文档

| 文档 | 内容 |
|---|---|
| [TUTORIAL-p1-01.md](TUTORIAL-p1-01.md) | **第一课**：创建两个官方工程（IDEA / 网站 / 命令行）→ 启动 → 改配置 → 加代码；§10 讲骨架与原版工程的差异 |
| [TUTORIAL-p1-02.md](TUTORIAL-p1-02.md) | **第二课**：第一条业务闭环——上传音频 → 存库 → 列表展示（MySQL + Flyway + MyBatis-Plus + 上传接口） |
| [TUTORIAL-p1-03.md](TUTORIAL-p1-03.md) | **第三课**：让音频能听、能删、能搜——流式播放 + 删除（库+文件）+ 关键词搜索 |

| [SQL-CHEATSHEET.md](SQL-CHEATSHEET.md) | MySQL 常用命令小抄：终端 vs `mysql>` 别混、建库建表、增删改查、报错对照 |
| [PLAN.md](PLAN.md) | 施工图：产品定义、三阶段路线、技术栈、数据模型、API、风险清单 |

## 目录

```text
Tonika/
├── README.md
├── PLAN.md
├── TUTORIAL-p1-01.md
├── TUTORIAL-p1-02.md
├── TUTORIAL-p1-03.md
├── SQL-CHEATSHEET.md
├── frontend/        Vue 3 + TypeScript + Vite
└── backend/         Spring Boot 4.2.0 + Maven Wrapper
```

## 快速开始

三条服务，按顺序起：

```bash
# 1) 数据库（一次即可，之后开机自启；骨架阶段还没用到，但先确认它在）
brew services start mysql@8.4
mysql -u root -e "select version();"

# 2) 后端
cd backend
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
./mvnw spring-boot:run

# 3) 前端
cd frontend
pnpm install     # 首次
pnpm dev
```

打开 <http://localhost:5173>，点「检查后端」，出现绿色文字即说明：

```text
浏览器 → Vite(5173) → 代理 /api → SpringBoot(8080) → JSON
```

## 验证命令

```bash
curl localhost:8080/api/ping        # 直连后端
curl localhost:5173/api/ping        # 经 Vite 代理

cd backend  && ./mvnw test          # 后端单测（含 @WebMvcTest 契约测试）
cd frontend && pnpm build           # 类型检查 + 构建
cd frontend && pnpm exec vitest run # 前端单测
```

## 后端两个必知的版本坑

1. **pom 的 parent 版本**：生成器可能写 `4.2.0.RELEASE`，Maven 中央仓库只有 `4.2.0`，必须改。
2. **Spring Boot 4 改名**：`spring-boot-starter-web` → `spring-boot-starter-webmvc`；
   `@WebMvcTest` 的包变成 `org.springframework.boot.webmvc.test.autoconfigure`。
3. P3 接 MyBatis-Plus 时用 `mybatis-plus-spring-boot4-starter`，不要用普通 `boot-starter`。

## 现在**没有**的东西

数据库连接、音频解码、chroma、和弦识别、定调、建议生成——这些是 P1 之后逐个加的。
骨架故意保持空，是为了让每一步都能单独验证。
