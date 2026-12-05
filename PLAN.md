# Tonika · 拆曲

> 丢一首歌进去，它告诉你：**这是什么调、走了什么和弦、该怎么改编、即兴弹什么。**

- **形态**：localhost 本地应用（阶段一），单机部署
- **当前状态**：P0 骨架已完成（前后端连通、MySQL 就绪），下一步 P1 / P2
- **文档版本**：v2 · 2026-12-04

---

## 0. 速览

| 项 | 内容 |
|---|---|
| 阶段一 | 传统全栈：上传音频 → 本地解析 → 定调 / 和弦走向 / 改编建议 / 即兴建议 → 存库 |
| 阶段二 | 音频精度升级、MIDI 通道、麦克风实时、外部接口对拍、走向生成 |
| 阶段三 | Agent 编曲助教（自然语言调工具） |
| 阶段一技术栈 | Vue3 + TS + Vite + **Essentia.js(WASM)** / **Spring Boot 4.2.0** + MySQL 8.4 |
| 阶段一估时 | 业余 3–4 周（约 40–60 小时） |
| 关键路径 | P2 特征提取 → P3 和弦识别 → P4/P5 调性与走向 → P6 建议 |

**一句话原则**：阶段一**不引入任何 AI 模型**。定调、和弦识别、走向分析全是信号处理 + 乐理算法，可解释、可单测。

---

## 1. 产品定义

### 1.1 用户故事

> 我把一首歌的 mp3 拖进去，等十几秒，页面告诉我：**Ab 大调（置信度 87%）**，主歌是 `IV–V–iii–vi`（王道進行），副歌升了全音；然后给我一份改编思路（我音域到 G4 该怎么移调、E7 换 sus4 保留张力）和即兴建议（用 Ab 五声、强拍落 1/3/5、避开 4 音），结果存进"我的曲库"。

### 1.2 阶段一功能清单（MVP）

| # | 功能 | 说明 |
|---|---|---|
| F1 | 音频上传 | mp3 / wav / ogg / m4a / flac，≤ 8 分钟，拖拽 + 选择文件 |
| F2 | 本地解码与特征提取 | 浏览器内完成：降混 → 重采样 → STFT → chroma + 节拍 + BPM |
| F3 | 定调 | key + mode + 置信度 + 2 个备选 |
| F4 | 和弦识别 | 带时间戳的和弦序列，随播放高亮 |
| F5 | 走向分析 | 罗马数字、段落切分、常见走向模板匹配 |
| F6 | 改编建议 | 按音域移调、加音、副歌升调、编配建议（规则引擎） |
| F7 | 即兴建议 | 可用音阶、chord tones、avoid notes、指板图 / 键盘图 |
| F8 | 结果入库 | 曲库列表、搜索、删除（软删）、重看分析 |
| F9 | 手动修正 | 识别错的和弦可以点开改一个（不提供整首手输） |
| F10 | 练习记录 | 时长 / BPM / 自评，近 30 天统计 |

### 1.3 明确不做（红线）

- ❌ 不做扒谱（音符级 transcription）
- ❌ 不做音源分离（人声/伴奏）
- ❌ 不做多轨、混音、DAW 功能
- ❌ 不做社区 / 分享广场
- ❌ 不把任何公开接口放进主链路（接口挂了产品不能瘫）
- ❌ 阶段一不接 AI 模型、不接 LLM

---

## 2. 技术栈

### 2.1 前端

| 用途 | 选型 | 备注 |
|---|---|---|
| 框架 | Vue 3 + TypeScript | 用 `npm create vue@latest` 生成 |
| 构建 | Vite | 同上 |
| 路由 / 状态 | Vue Router 4 / Pinia | — |
| UI | Element Plus | 表格、表单、弹窗。**P0 骨架未引入**，等 P7 曲库页真的需要表格时再加，避免骨架被依赖拖重 |
| **音频解码与 DSP** | **Essentia.js**（WASM） | 分帧、窗函数、频谱、**Chroma**、节拍、调性。**AGPL v3**，锁版本 |
| 和弦匹配参考 | [@audio/mir-chord](https://www.npmjs.com/package/@audio/mir-chord)（MIT） | 24 模板 + Viterbi，读源码当教材；正式实现放后端 |
| 波形与定位 | wavesurfer.js | 点波形跳到对应和弦 |
| 试听（可选） | Tone.js | 和弦试听 / 节拍器 |
| 测试 | Vitest + Vue Test Utils；Playwright（可选） | 纯函数用 Vitest |
| 规范 | ESLint + Prettier | — |

**必须**：DSP 跑在 **Web Worker** 里，主线程只负责 UI 和进度条。

### 2.2 后端

| 用途 | 选型 | 备注 |
|---|---|---|
| 语言 / 框架 | **JDK 21** + **Spring Boot 4.2.0** | 官方生成器当前只提供 4.x；工程由 start.spring.io 生成，不是手写 |
| Web | Spring Web MVC | — |
| 安全 | Spring Security + JWT（jjwt） | BCrypt 存密码 |
| ORM | MyBatis-Plus（**`mybatis-plus-spring-boot4-starter`** 3.5.19）+ 手写 XML | Spring Boot 4 必须用 boot4 版本；普通 `boot-starter` 只支持 SB2/3 |
| 迁移 | Flyway | 别再手动导 sql |
| 校验 | Bean Validation | `@Valid` + 全局异常处理 |
| 文档 | springdoc-openapi | Swagger UI 自测 |
| 测试 | JUnit 5 + Testcontainers | 起真 MySQL 跑集成测试 |
| 构建 | Maven Wrapper（`mvnw`） | **不用单独装 Maven** |
| 阶段三 | Spring AI | function calling |

### 2.3 数据与基础设施

| 用途 | 选型 | 备注 |
|---|---|---|
| 数据库 | MySQL 8.4 LTS | 用 Homebrew 直接跑宿主机（见 §4.2），localhost 项目不引入 Docker |
| 本地文件 | `backend/storage/audio/` | localhost 阶段原文件存本地，方便回放与重算 |
| 编排 | Docker Compose | mysql + backend + nginx |
| CI | GitHub Actions | lint + test + build |
| 反向代理（可选） | Nginx | 阶段一可不做，前后端各起各的 |

### 2.4 版本策略

- **不抄博客里的版本号**。前端用 `npm create vue@latest`，后端用 `start.spring.io`，以生成器给的为准。
- 关键库（Essentia.js）**锁死版本**，它官方声明 API 仍在演进、不保证向后兼容。
- `package.json` / `pom.xml` 里不要出现 `latest` / `^` 大范围浮动（Essentia.js 除外，它必须精确锁定）。

---

## 3. 架构与数据流

```text
┌─────────────────────────── 浏览器 ────────────────────────────┐
│  文件选择 / 拖拽                                                │
│      ↓                                                         │
│  decodeAudioData  →  降混单声道  →  重采样 22050                │
│      ↓                                                         │
│  Web Worker: Essentia.js                                        │
│      STFT → Chroma(N×12) → 节拍/BPM                             │
│      ↓                                                         │
│  POST /api/tracks/analyze                                       │
│      · chroma 二进制（Float32）                                 │
│      · 原音频文件（localhost 阶段一并上传存档）                  │
└────────────────────────────────────────────────────────────────┘
                              ↓
┌──────────────────────────── 后端 ──────────────────────────────┐
│  ChromaAnalyzer：24 模板余弦匹配 → Viterbi(HMM) 平滑            │
│  KeyEstimator：Krumhansl-Schmuckler 相关 → key + mode + 置信度  │
│  RomanAnalyzer：和弦 → 音级 → 罗马数字 → 模板匹配                │
│  SuggestionEngine：规则引擎 → 改编 / 即兴建议                    │
│  ↓                                                              │
│  MySQL：tracks / analyses / practice_logs / users               │
└────────────────────────────────────────────────────────────────┘
```

### 3.1 为什么这样分工

| 决策 | 理由 |
|---|---|
| DSP 放浏览器 | 不用在服务器装 librosa/ffmpeg，省掉一整个 Python 服务；音频不出本机，隐私好；上传体积小 |
| 和弦匹配放 Java | 纯数学逻辑，最需要单测和反复调参；放后端能用 JUnit 固定住行为 |
| 只传 chroma，不传 PCM | 3 分钟歌的 chroma 约 170KB（Float32），传 PCM 是 100MB 量级 |
| localhost 仍存原音频 | 方便回放、手动修正、将来换算法重算；正式部署再改成"可选上传" |

### 3.2 数据契约（前后端唯一约定）

```jsonc
// chroma 上传（multipart）
//   field: chroma  —— Buffer，Float32LE，形状 [frames, 12]，行优先
//   field: meta    —— JSON 字符串
{
  "durationSec": 213.4,
  "sampleRate": 22050,
  "hopSize": 512,
  "bpm": 128.0,
  "beats": [0.47, 0.94, 1.41],   // 秒
  "onSets": [0.47, 1.40]
}
```

**行数 × 12 × 4 字节 = 文件大小**，后端先校验长度再解析，防脏数据。

---

## 4. 环境准备

### 4.1 本机现状（2026-12-04 实测，已装齐）

| 工具 | 状态 |
|---|---|
| macOS 26.5.1 / arm64 | ✅ |
| Node v24.20.0 | ✅ |
| pnpm 11.25.0 | ✅ |
| npm 11.19.0 | ⚠️ 缓存目录有 root 拥有文件（EACCES），本项目改用 pnpm |
| git 2.50.1 | ✅ |
| Homebrew | ✅ |
| JDK 21.0.13.1 | ✅ `brew install openjdk@21`（keg-only） |
| Maven 3.10.2 | ✅ `brew install maven`，并已生成 `mvnw` |
| MySQL 8.4.13 | ✅ `brew install mysql@8.4` + `brew services start`，已建库 `tonika` |
| Docker | ❌ 未安装（不必要：MySQL 直接跑宿主机） |
| ffmpeg | ❌ 未安装（阶段二可选） |

### 4.2 安装命令（已执行）

```bash
# 关掉 brew 自动更新，否则会卡在 git fetch（实测卡了十几分钟）
HOMEBREW_NO_AUTO_UPDATE=1 brew install openjdk@21 maven mysql@8.4

# 启动 MySQL 并建库
brew services start mysql@8.4
mysql -u root -e "CREATE DATABASE tonika DEFAULT CHARSET utf8mb4 COLLATE utf8mb4_unicode_ci;"
```

> 原计划用 Docker 起 MySQL。实测 Docker 未安装、且需要先起虚拟机（colima/Docker Desktop），
> 对 localhost 学习项目是纯成本，因此改为 Homebrew 直接跑宿主机 MySQL。
> `docker-compose.yml` 留到需要多服务编排（阶段二加 Python 服务）时再引入。

### 4.3 验证

```bash
java -version                          # openjdk 21.0.13.1
mvn -v                                 # Apache Maven 3.10.2
mysql -u root -e "select version();"   # 8.4.13
```

`JAVA_HOME` 已追加到 `~/.zshrc`（因为 `openjdk@21` 是 keg-only，不会自动进 PATH）：

```bash
# >>> Tonika JDK21 >>>
export JAVA_HOME="/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home"
export PATH="$JAVA_HOME/bin:$PATH"
# <<< Tonika JDK21 <<<
```

### 4.4 端口与目录约定

| 服务 | 端口 |
|---|---|
| 前端（vite dev） | 5173 |
| 后端（SpringBoot） | 8080 |
| MySQL | 3306 |

```text
Tonika/
├── PLAN.md                 ← 本文档
├── README.md               ← 启动说明（建项目时生成）
├── docker-compose.yml      ← mysql（+ 可选 nginx）
├── frontend/               ← Vue3 + Vite
│   ├── src/
│   │   ├── core/           ← 纯 TS：乐理、格式化（可 Vitest）
│   │   ├── workers/        ← chroma.worker.ts
│   │   ├── views/
│   │   ├── components/
│   │   └── stores/
│   └── package.json
└── backend/                ← Spring Boot 4.2.0（官方 start.spring.io 工程）
    ├── src/main/java/.../
    │   ├── controller/
    │   ├── service/
    │   ├── analysis/       ← ChromaAnalyzer / KeyEstimator / RomanAnalyzer
    │   ├── suggestion/     ← 规则引擎
    │   └── mapper/
    ├── src/main/resources/
    │   ├── db/migration/   ← Flyway
    │   └── application.yml
    ├── storage/audio/      ← 上传的原音频（.gitignore）
    └── pom.xml
```

> 磁盘上的实际目录名是 `Tonika`（大写 T）。macOS 文件系统大小写不敏感，
> 若要统一成小写 `tonika`，必须走两步：`mv Tonika __tmp && mv __tmp tonika`。

### 4.5 配置来源

**不用环境变量做配置来源**。数据库连接等写在 `application.yml` 的默认值里，本地覆盖用 `application-local.yml`；前端 API 地址写在 `src/config.ts` 里（默认 `http://localhost:8080`）。

---

## 5. 数据模型

```sql
CREATE TABLE users (
  id            BIGINT PRIMARY KEY AUTO_INCREMENT,
  username      VARCHAR(64)  NOT NULL UNIQUE,
  password_hash VARCHAR(100) NOT NULL,
  nickname      VARCHAR(64),
  vocal_low     TINYINT,               -- MIDI 音高，如 55 = G3
  vocal_high    TINYINT,               -- 如 67 = G4
  created_at    TIMESTAMP DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE tracks (
  id          BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id     BIGINT NOT NULL,
  title       VARCHAR(128) NOT NULL,
  artist      VARCHAR(128),
  filename    VARCHAR(255),            -- storage/audio 下的文件名
  duration_sec DECIMAL(8,2),
  sample_rate INT,
  bpm         DECIMAL(6,2),
  created_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  deleted_at  TIMESTAMP NULL,
  KEY idx_user (user_id, deleted_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE analyses (
  id             BIGINT PRIMARY KEY AUTO_INCREMENT,
  track_id       BIGINT NOT NULL UNIQUE,
  engine_version VARCHAR(32) NOT NULL,       -- 算法改了就升版本，便于重算对比
  key_pc         TINYINT NOT NULL,           -- 0-11
  mode           VARCHAR(16) NOT NULL,       -- major/minor/dorian/...
  confidence     DECIMAL(4,3),               -- 0.000-1.000
  alternatives   JSON,                       -- 备选调性
  chords         JSON NOT NULL,              -- [{start,end,label,root,quality,confidence}]
  roman          JSON,                       -- [{start,end,degree,quality}]
  sections       JSON,                       -- [{name,start,end}]
  templates      JSON,                       -- ["王道進行 IV-V-iii-vi"]
  suggestions    JSON,                       -- {arrangement:[...], improvisation:{...}}
  created_at     TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  KEY idx_track (track_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE practice_logs (
  id         BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id    BIGINT NOT NULL,
  track_id   BIGINT NULL,
  minutes    INT NOT NULL,
  bpm        INT,
  rating     TINYINT,                 -- 自评 1-5
  practiced_at DATE NOT NULL,
  KEY idx_user_date (user_id, practiced_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
```

**说明**

- 和弦时间线用 JSON 存：读多写少、整体读写，不拆表更省事。想练范式化的话，可拆出 `chord_events` 表。
- **不存 chroma**：体积大、可重算。真要重算，用存档的原音频重跑一遍。
- `engine_version` 是伏笔：算法升级后能标出"这条分析是旧引擎算的"。

---

## 6. API

```text
认证
  POST   /api/auth/register
  POST   /api/auth/login
  GET    /api/users/me

分析与曲库
  POST   /api/tracks/analyze          multipart: file + chroma + meta
                                      → 返回完整分析结果（不落库）
  POST   /api/tracks                  { title, artist, analysisId } 落库
  GET    /api/tracks?page=1&size=20&q=
  GET    /api/tracks/{id}             含分析结果
  DELETE /api/tracks/{id}             软删
  PATCH  /api/analyses/{id}/chords    手动修正单个和弦
  POST   /api/tracks/{id}/reanalyze   用当前引擎重算

建议
  GET    /api/tracks/{id}/suggestions 改编 + 即兴

练习
  POST   /api/practice/logs
  GET    /api/practice/stats?range=30d
```

**统一响应**：`{ code, message, data }`；错误走 `@RestControllerAdvice`，前端拦截器统一处理 401。

---

## 7. 阶段计划

### 7.1 阶段一：传统全栈（约 3–4 周业余）

| 阶段 | 前端 | 后端 | 验收（硬指标） | 估时 |
|---|---|---|---|---|
| **P0 骨架** ✅ | create-vue `--bare` + 路由 + Vite 代理 + 两块卡片 | **official start.spring.io 工程（4.2.0）** + `/api/ping` + `ApiResponse` + `@WebMvcTest` | `./mvnw spring-boot:run` + `pnpm dev` 起来；`curl :5173/api/ping` 返回 `code:0` | 0.5d |
| **P1 上传解码** | 拖拽上传、格式/时长校验、`decodeAudioData`、波形、Worker 骨架、进度条 | `POST /api/tracks/analyze` 收 multipart 并落盘 | 上传 mp3 → 波形出来、时长正确；Worker 里能打印 12 维 chroma | 2d |
| **P2 特征提取** ⭐ | Essentia.js 管线：降混 → 重采样 22050 → FrameCutter(2048/hop 512) → 窗 → 频谱 → Chroma；热力图；BPM/节拍 | 只收不存 | **弹一个 C 大三和弦，chroma 峰值必须落在 C/E/G**；3 分钟歌分析 < 60s | 2–3d |
| **P3 和弦识别** ⭐ | 和弦时间线、播放联动高亮、手动改单个和弦 | 24 模板余弦 + **Viterbi 平滑**；置信度输出 | 自己弹 `C–Am–F–G` 录一段，召回率 > 70% | 3–4d |
| **P4 定调/调式** | key + 置信度 + 2 个备选 | Krumhansl-Schmuckler 相关；调式靠特征音（b3/b6/b7） | 5 首已知调性的歌，≥ 4 首判对 | 2d |
| **P5 走向/段落** | 段落分组时间线、段名可编辑 | 罗马数字转换、模板匹配（王道/丸サ/小室/4536）、段落切分 | `Am–F–G–C` 在 C 大调下必须解析成 `vi–IV–V–I` 且命中"小室進行" | 2d |
| **P6 改编/即兴** | 建议卡片、指板图、键盘图 | 规则引擎：音域移调、加 9th/7th、副歌升调、节奏型；即兴给音阶/chord tones/avoid notes | 每条建议都能说出"为什么"，不是套话 | 2–3d |
| **P7 曲库/练习** | 列表、搜索、标签、练习记录、30 天统计 | CRUD + 统计 SQL | 分析结果能存、能搜、能删、能重看 | 2d |
| **P8 工程化** | ESLint/Prettier 收敛 | 校验、全局异常、Testcontainers、CI、Compose、README | CI 绿；换机器一键起 | 2d |

**深度只押两处**：P2（chroma 准不准）和 P3（和弦召回率）。这两个过不了，后面全白搭。

### 7.2 阶段二：把"能听"做扎实

| 工作 | 前端 | 后端 / 外部 | 价值 |
|---|---|---|---|
| 兼容性兜底 | 解码失败提示、引导转格式 | ffmpeg 转码接口（可选） | 覆盖 Safari 不认 ogg 的情况 |
| MIDI Pro 通道 | 上传 `.mid` | 解析 SMF → 直接展开和弦（精度≈100%） | 给 DAW 用户，同时当**对拍基准** |
| 麦克风实时 | `getUserMedia` + 流式 chroma | 流式匹配接口 | 弹一段立刻看和弦，练习神器 |
| 外部对拍 | — | AcousticBrainz（按 MBID 查 key）、GetSongBPM（BPM/调性） | **只做参考值**，不做主链路 |
| 走向生成 | 候选列表 + 试听 | 马尔可夫（基于你的走向库统计）+ 乐理约束 | 为阶段三铺路 |
| 精度升级（可选） | — | chroma 喂小型 CNN | 前面不够用才做 |

### 7.3 阶段三：Agent 编曲助教

```text
工具：analyze · to_roman · match_template · suggest_arrangement
     · suggest_improvisation · transpose_for_range · render_fretboard
```

> **你**：这首副歌我想改成木吉他独奏，我音域到 G4。
> **Agent**：`transpose_for_range` → 降到 Ab，`suggest_arrangement` → "E7 换 E7sus4 保留张力"，附指板图。

技术：Spring AI 的 function calling 就够，不需要独立 Agent 框架。

### 7.4 关键路径

```text
P0 → P1 → P2 ⭐ → P3 ⭐ → P4 → P5 → P6 → P7 → P8
                  └──── P4/P5 可并行 ────┘
```

**P2 是第一道生死线**：如果 chroma 出不来或不准，先别碰后端，回到解码和重采样。

---

## 8. 关键技术决策（附理由）

| # | 决策 | 理由 | 代价 |
|---|---|---|---|
| D1 | DSP 放浏览器（Essentia.js） | 不装服务端音频栈；音频不出本机；上传体积从 100MB 降到 170KB | WASM 包体、AGPL、需要 Web Worker |
| D2 | chroma 用二进制不用 JSON | JSON 体积膨胀 5–10 倍，解析慢 | 需要约定字节序与形状 |
| D3 | 和弦匹配放 Java | 最需要单测；参数常调 | Java 手写 FFT 不现实 → 所以只做模板匹配，不碰波形 |
| D4 | MIDI 不做主入口 | 普通用户拿不到 | 但它是最好的对拍基准 |
| D5 | 阶段一不上传音频给"分析"用 | 分析在浏览器完成 | localhost 仍存档原文件，便于回放与重算 |
| D6 | 和弦时间线存 JSON | 读多写少、整体读写 | 难做跨歌曲的 SQL 聚合（阶段一不需要） |

---

## 9. 风险与坑

| 坑 | 现象 | 对策 |
|---|---|---|
| 内存爆 | 5 分钟立体声 44.1k ≈ 100MB Float32 | **先降混 + 重采样**，再进 FFT |
| UI 卡死 | 分析时页面无响应 | 必须 Web Worker + 进度条 |
| ogg 在 Safari 解不了 | `decodeAudioData` 抛错 | 阶段一提示转 wav；阶段二 ffmpeg 兜底 |
| 精度预期过高 | 用户觉得"识别不准" | **展示置信度** + 允许手动修正；README 写明精度区间 |
| Essentia.js 版本漂移 | 升级后行为变化 | 精确锁定版本，记录在 `package.json` |
| AGPL 许可 | 将来商用受限 | 现在就记下；真商用换自实现 FFT |
| 中文/特殊字符 | 标题、文件名乱码 | 全链路 `utf8mb4` |
| 分析结果不可复现 | 调参后新旧结果混在一起 | `engine_version` 列 + 重算接口 |
| **Initializr 版本号假象** | 生成的 pom 写 `4.2.0.RELEASE`，Maven 中央仓库只有 `4.2.0` | 手动改成 `4.2.0`；`curl` 下载时直接传 `bootVersion=4.2.0` |
| **Spring Boot 4 改名** | `spring-boot-starter-web` → `spring-boot-starter-webmvc`；`@WebMvcTest` 换包 | 以生成器产物为准，别抄 3.x 教程 |
| MyBatis-Plus 不兼容 SB4 | 普通 `mybatis-plus-boot-starter` 依赖 SB 2.7 | 用 `mybatis-plus-spring-boot4-starter` 3.5.19（已验证可下载） |

---

## 10. 验收标准（Definition of Done）

阶段一完成的标志，全部满足才算：

- [ ] 拖入一首 mp3，60 秒内出完整结果（定调 / 和弦 / 走向 / 建议）
- [ ] `Am–F–G–C` 的测试音频被识别为 C 大调 `vi–IV–V–I` 并命中"小室進行"
- [ ] 弹一个 C 大三和弦，chroma 峰值在 C/E/G
- [ ] 5 首已知调性的歌，至少 4 首判对
- [ ] 分析结果能入库，重启后能完整还原
- [ ] 手动改一个和弦后，走向和建议随之更新
- [ ] 后端单元测试覆盖：模板匹配、Viterbi、定调、罗马数字（≥ 30 个用例）
- [ ] `docker compose up` + `pnpm dev` 能从零起服务
- [ ] README 写明：环境要求、启动步骤、已知精度范围、不做什么

---

## 11. 参考资料

- [Essentia.js](https://mtg.github.io/essentia.js/) — 浏览器端音频分析（WASM，AGPL v3）
- [@audio/mir-chord](https://www.npmjs.com/package/@audio/mir-chord) — 24 模板 + Viterbi 参考实现（MIT）
- [AcousticBrainz](https://acousticbrainz.org/) — 2022 年停止收集，数据冻结，按 MBID 可查 key/scale
- [Spotify audio-features](https://developer.spotify.com/documentation/web-api/reference/get-audio-features) — 2024 年底对新应用关闭，不要依赖
- Krumhansl & Schmuckler (1982) — 调性判定的音级轮廓相关法
- Fujishima (1999) — 和弦模板匹配

---

## 12. 变更记录

| 日期 | 版本 | 变更 |
|---|---|---|
| 2026-12-04 | v1 | 初版：确定形态（localhost）、输入（音频为主）、三阶段路线、环境实测 |
| 2026-12-04 | v2 | 项目更名为 **Tonika**（原 Bunkai）；同步标题、目录树、版本号 |
| 2026-12-04 | v3 | P0 骨架落地：环境实测并装齐（JDK21/Maven/MySQL，Docker 改 brew MySQL）；补 `README.md`、`TUTORIAL.md`；P0 验收改为真实可达标准 |
| 2026-12-04 | v4 | 后端改为 **官方 start.spring.io 工程**（Spring Boot 4.2.0）；记录 `.RELEASE` 版本号坑、SB4 starter 改名、`@WebMvcTest` 换包、MyBatis-Plus 需 boot4 starter；TUTORIAL 重写为"从零手敲"版 |
