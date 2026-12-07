# MySQL 常用命令小抄（Tonika）

> 只记会用到的。每条以 `;` 结尾，除非特别说明。

---

## 0. 先分清两个地方（你上次就卡在这）

| 地方 | 提示符长什么样 | 能跑什么 |
|---|---|---|
| **系统终端**（zsh / PowerShell） | `%` 或 `$` | `mysql -u root ...`、`brew ...`、`ls` |
| **MySQL 客户端** | `mysql>` | 只有 SQL（`show databases;` 等） |

两条硬规则：

1. **`mysql -u root -e "..."` 只能在系统终端跑**，进了 `mysql>` 就不能再这么写。
2. **`->` 是"续行提示"**，不是新命令——它表示上一条语句还没结束（缺 `;`）。

### 你上次的两条命令，正确写法

```text
mysql> show database
```

- 错在：少了 `s`，而且是 `DATABASES` 复数。
- 正确：`show databases;`

```text
mysql> mysql -u root -e "show databases;" | grep tonika
```

- 错在：已经进了 `mysql>`，这里只认 SQL，不认 shell 命令。
- 正确：先 `exit` 回到系统终端，再执行那一句。

```text
mysql> exit
    -> show databases
```

- 卡在 `->` 时，`exit` 不是命令，只是这条语句的一部分。
- 想取消：输入 `\c` 回车。
- 想退出：先补 `;` 把当前语句结束，再 `exit`；或者直接 `Ctrl+D`。

---

## 1. 连接与退出

```bash
# 进入交互式客户端
mysql -u root

# 进入并直接切到 tonika 库
mysql -u root tonika

# 在系统终端执行一条 SQL 就退出（脚本里最常用）
mysql -u root -e "show databases;"
```

退出交互式：

```sql
exit;        -- 或 quit; 或 \q
```

也可以直接 `Ctrl + D`。

---

## 2. 数据库

```sql
-- 看所有库
SHOW DATABASES;

-- 建库（带字符集，中文不乱码）
CREATE DATABASE IF NOT EXISTS tonika
  DEFAULT CHARSET utf8mb4
  COLLATE utf8mb4_unicode_ci;

-- 切换当前库
USE tonika;

-- 看当前在哪个库
SELECT DATABASE();

-- 删库（危险，Tonika 里别用）
DROP DATABASE tonika;
```

---

## 3. 表

```sql
-- 看当前库有哪些表
SHOW TABLES;

-- 看表结构（字段、类型、是否可空、默认值、主键）
DESC tracks;

-- 看建表语句（含引擎、字符集、索引）
SHOW CREATE TABLE tracks;

-- 看某张表的索引
SHOW INDEX FROM tracks;

-- 删表（Flyway 管理的表别手动删）
DROP TABLE tracks;

-- 改名
RENAME TABLE tracks TO tracks_old;
```

> `DESC` 是 `DESCRIBE` 的简写。

---

## 4. 数据：增删改查

### 查

```sql
-- 全部（数据多了别这么干）
SELECT * FROM tracks;

-- 指定列
SELECT id, title, size_bytes FROM tracks;

-- 最新 10 条
SELECT * FROM tracks ORDER BY id DESC LIMIT 10;

-- 条件
SELECT * FROM tracks WHERE title = '测试歌';

-- 模糊匹配
SELECT * FROM tracks WHERE original_name LIKE '%.mp3';

-- 计数
SELECT COUNT(*) FROM tracks;

-- 分页：跳过 0 条，取 10 条
SELECT * FROM tracks ORDER BY id DESC LIMIT 10 OFFSET 0;
```

### 增

```sql
-- id 是 AUTO_INCREMENT，不用写
INSERT INTO tracks (title, original_name, stored_name, size_bytes, content_type)
VALUES ('测试', 'a.mp3', 'uuid-1234.mp3', 5242880, 'audio/mpeg');

-- 看刚插入的 id
SELECT LAST_INSERT_ID();
```

### 改

```sql
-- 一定要带 WHERE，否则全表都改
UPDATE tracks SET title = '新标题' WHERE id = 1;
```

### 删

```sql
-- 一定要带 WHERE，否则全表清空
DELETE FROM tracks WHERE id = 1;
```

---

## 5. Tonika 项目里最常用的几条

```sql
-- 进库
USE tonika;

-- 表都建好了吗（应该有 tracks 和 flyway_schema_history）
SHOW TABLES;

-- 看字段对不对
DESC tracks;

-- 看最近上传的 10 条
SELECT id, title, original_name, size_bytes, created_at
FROM tracks
ORDER BY id DESC
LIMIT 10;

-- 看 Flyway 执行过哪些迁移
SELECT version, description, success, installed_on
FROM flyway_schema_history;
```

在**系统终端**里一条命令搞定：

```bash
mysql -u root tonika -e "SELECT id, title FROM tracks ORDER BY id DESC LIMIT 5;"
```

---

## 6. 常见报错对照

| 报错 / 现象 | 原因 | 处理 |
|---|---|---|
| `ERROR 1064 (42000): You have an error in your SQL syntax` | SQL 拼错，或少了分号 | 检查 `;`、逗号、关键字拼写 |
| `ERROR 1046 (3D000): No database selected` | 没 `USE tonika;` | 先切库，或 `mysql -u root tonika` |
| `ERROR 1049 (42000): Unknown database 'tonika'` | 库没建 | `CREATE DATABASE tonika ...` |
| `ERROR 1051 (42S02): Unknown table 'tracks'` | 表没建 / 不在当前库 | `SHOW TABLES;` 确认 |
| `ERROR 1054 (42S22): Unknown column 'xxx'` | 列名写错 | `DESC tracks;` 看真实列名 |
| `ERROR 1146 (42S02): Table 'tonika.tracks' doesn't exist` | 迁移没跑 / 表被删 | 重启后端让 Flyway 执行 |
| 提示符变成 `->`，回车没反应 | 上一条语句没结束（缺 `;`） | 补 `;` 执行，或 `\c` 取消 |
| `Can't connect to local MySQL server` | MySQL 没启动 | `brew services start mysql@8.4` |
| `Access denied for user 'root'@'localhost'` | 密码不对 | Homebrew 默认空密码，`-p` 不要加 |
| 中文乱码 | 库/表/连接不是 utf8mb4 | 建库建表用 `utf8mb4`，连接加 `characterEncoding=utf8` |

---

## 7. 几个必须记住的语法点

| 点 | 说明 |
|---|---|
| 每条语句以 `;` 结尾 | 忘了就会一直停在 `->` |
| 关键字不区分大小写 | `select` / `SELECT` 都行，习惯大写 |
| 字符串用单引号 | `'abc'`；双引号在 MySQL 里也能用，但跨库不稳 |
| 注释 | `-- 注释`（`--` 后要有空格）或 `/* 注释 */` |
| `NULL` 不能直接用 `=` 比较 | 用 `IS NULL` / `IS NOT NULL` |
| `DELETE` / `UPDATE` 必须带 `WHERE` | 不带就是全表操作，先 `SELECT` 确认再改 |
| 表名在 Linux 上区分大小写 | 统一小写最安全 |

---

## 8. 一条命令速查（系统终端）

```bash
# 看版本
mysql -u root -e "select version();"

# 看所有库
mysql -u root -e "show databases;"

# 看 tonika 的表
mysql -u root tonika -e "show tables;"

# 看 tracks 结构
mysql -u root tonika -e "desc tracks;"

# 查 5 条数据
mysql -u root tonika -e "select id, title from tracks order by id desc limit 5;"

# 执行一个 .sql 文件
mysql -u root tonika < some.sql
```
