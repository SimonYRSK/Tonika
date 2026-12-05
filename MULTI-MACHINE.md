# 多机开发环境（Mac 工作日 + Windows 周日）

> 目标：两台机器写同一个 Tonika，不踩"我这能跑你那不能跑"。
> 本文只讲**环境**；项目怎么搭见 [TUTORIAL-p1-01.md](TUTORIAL-p1-01.md)。

---

## 0. 结论

**不要把整个开发环境塞进 Docker。Windows 上把 Node + JDK 装好就行。**

理由：

1. 当前阶段（P1）还**用不到 MySQL**，只需要 Node 和 JDK；
2. Node / JVM 项目天然跨平台，不像 CUDA、某些 C++ 库那样非容器不可；
3. Windows 上全 Docker 意味着 WSL2 + 项目挂载，`node_modules` 和 Vite 热更新的 I/O 会明显变慢。

Docker 真正值得用的地方是**数据库（P3）和 CI**，不是日常写代码。

---

## 1. Windows 环境预检（装之前先跑一遍）

打开 **PowerShell**（不是 CMD），逐条执行：

```powershell
java -version
node -v
pnpm -v
git --version
```

对照下表判断：

| 命令 | 期望 | 没装的典型报错 |
|---|---|---|
| `java -version` | `openjdk version "21.x"` | `无法将"java"项识别为 cmdlet` |
| `node -v` | `v24.x`（或 >= 22.18） | `无法将"node"项识别为 cmdlet` |
| `pnpm -v` | `11.x` | `无法将"pnpm"项识别为 cmdlet` |
| `git --version` | `git version 2.x` | 同上 |

> 版本不对（比如 java 是 17 或 8）也算"没装对"——**Spring Boot 4.2 要求 JDK 21**。

---

## 2. Windows 安装（一次性）

```powershell
# 1) Node 24 LTS
winget install OpenJS.NodeJS.LTS

# 2) JDK 21
winget install EclipseAdoptium.Temurin.21.JDK

# 3) Git
winget install Git.Git

# 4) pnpm（先试 corepack，Node 自带）
corepack enable
corepack prepare pnpm@11 --activate
```

如果第 4 步提示 `corepack` 不存在，改用：

```powershell
npm install -g pnpm@11
```

**Maven 不用装。** 项目自带 Maven Wrapper（`backend/mvnw.cmd`），第一次运行会自动下载 Maven 3.10.2。

> 装完**关掉所有终端窗口重新打开**，否则 PATH 还是旧的，命令照样找不到。

---

## 3. 安装后验证

```powershell
java -version
node -v
pnpm -v
git --version
where.exe java
```

期望：

```text
openjdk version "21.0.x"
v24.x.x
11.x.x
git version 2.x
C:\Program Files\Eclipse Adoptium\jdk-21...\bin\java.exe
```

`where.exe java` 只应输出**一个**路径。出现多个（比如还残留 17 或 8）说明 PATH 里有旧 JDK，需要到"系统属性 → 环境变量"里把旧条目删掉。

---

## 4. Windows 第一次克隆仓库

```powershell
cd $HOME
git clone ssh://git@ssh.github.com:443/SimonYRSK/Tonika.git
cd Tonika
```

> 用 `ssh.github.com:443` 而不是 `github.com:22`——443 端口不容易被网络环境封。

克隆后先跑一次依赖安装（见下一节）。

---

## 5. 每次换机器的固定动作

### Mac（工作日）

```bash
cd ~/myrepo/Tonika
git pull
cd frontend && pnpm install
cd ../backend && ./mvnw spring-boot:run
```

### Windows（周日）

```powershell
cd $HOME\Tonika
git pull
cd frontend; pnpm install
cd ..\backend; .\mvnw.cmd spring-boot:run
```

### 说明

| 步骤 | 什么时候必须做 |
|---|---|
| `git pull` | **每次都做** |
| `pnpm install` | `package.json` / `pnpm-lock.yaml` 变过，或第一次在这台机器上跑 |
| 后端 `mvnw` | 每次启动；**不用单独装依赖**，Maven 会自己从 `~/.m2` 取，缺了会自动下 |

启动成功的标志（两边一样）：

```text
 :: Spring Boot ::                (v4.2.0)
Tomcat started on port 8080
```

验证接口：

```bash
curl localhost:8080/api/ping
```

Windows PowerShell 用：

```powershell
curl.exe localhost:8080/api/ping
```

---

## 6. 绝对不要跨机同步的东西

| 东西 | 为什么 | 怎么办 |
|---|---|---|
| `frontend/node_modules/` | 平台相关二进制（esbuild / rollup），Mac 的拷到 Windows 直接崩 | 每台机器自己 `pnpm install` |
| `backend/target/` | 编译产物 | 每台机器自己 `mvnw` 重编 |
| `.idea/` | IDE 配置带绝对路径 | `.gitignore` 已忽略 |
| MySQL 数据目录 | 只属于那台机器 | 靠 Flyway 迁移脚本保证 schema 一致（P3 做） |

前三个 `.gitignore` 已经覆盖。**不要用网盘、U 盘去同步 `node_modules`。**

---

## 7. 常见问题

| 现象 | 原因 | 处理 |
|---|---|---|
| `Port 8080 was already in use` | 上一个进程没退 | `netstat -ano \| findstr :8080` 找 PID → `taskkill /PID <pid> /F` |
| `.\mvnw.cmd` 提示不是命令 | 不在 `backend` 目录 | `cd backend` 再执行 |
| PowerShell 里 `./mvnw` 报错 | Windows 脚本是 `.cmd` | 用 `.\mvnw.cmd` |
| 装完 `pnpm -v` 还是找不到 | 终端没重开，PATH 没刷新 | 关掉所有终端重新打开 |
| `node_modules` 报 `Cannot find module` 或乱码 | 从 Mac 同步过来的 | 删掉 `node_modules` 重新 `pnpm install` |
| Git 推送卡住 | 22 端口被封 | remote 用 `ssh://git@ssh.github.com:443/...` |
| 中文路径/文件名乱码 | 终端编码 | PowerShell 执行 `chcp 65001` |
| 文件换行符被改 | 编辑器自动转换 | 别删 `backend/.gitattributes`（`mvnw` 用 LF、`*.cmd` 用 CRLF） |

---

## 8. 什么时候才上 Docker

| 时机 | 用 Docker 做什么 |
|---|---|
| **P3 接数据库** | `docker compose up -d mysql`，两台机器同一个 `mysql:8.4` 镜像，`down -v` 一键重置 |
| 想要 CI | GitHub Actions 用 service container 起 MySQL |
| 环境反复不一致、影响开发 | 再考虑 devcontainer（VS Code Remote-Containers） |

如果真要把整个项目放进容器：项目目录要放在 **WSL2 的文件系统**里
（`\\wsl$\Ubuntu\home\<你>\...`），不要放在 `C:\`，否则 Vite 热更新和 `node_modules` 读写会非常慢。
