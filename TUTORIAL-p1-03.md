# 第三课：让音频能听、能删、能搜

> 第二课做到了"能传、能存、能列"。这一课把曲库变成**能用的**：
> 点一下能播、不想要能删、多了能搜。
>
> 全部是传统全栈，不碰解码、不碰 WASM。解码和波形是第四课的事。

---

## 0. 本课目标与边界

**做完这一课，你应该能**：

| 能力 | 验收方式 |
|---|---|
| 播放 | 点"播放"，浏览器出声，进度条能拖 |
| 删除 | 点"删除"，记录从表格消失，文件也删掉 |
| 搜索 | 输入关键词，列表只剩匹配的 |

**本课不做**：

- ❌ 音频解码（`decodeAudioData`）
- ❌ 波形图、chroma
- ❌ 分页（数据量还小，`LIMIT 50` 够用）

> 边界很清楚：**这一课只做"文件层面的增删查 + 播放"**。
> 一旦开始写 `AudioContext`，失败原因就变成"采样率/声道/解码"，和本课无关。

---

## 1. 开工前自查

三条命令，全过再往下。

```bash
# ① 后端还活着吗（应返回 {"code":0,...}）
curl -s localhost:8089/api/tracks

# ② 前端还活着吗（应返回 HTML）
curl -s -o /dev/null -w "%{http_code}\n" localhost:5173/

# ③ 表和文件都在吗
mysql -u root tonika -e "select id, title, stored_name from tracks;"
ls -l backend/storage/audio/
```

预期：

```text
{"code":0,"message":"ok","data":[...]}
200
+----+--------+--------------------------------------+
| id | title  | stored_name                          |
+----+--------+--------------------------------------+
|  1 | 测试歌 | fd44b826-....mp3                     |
+----+--------+--------------------------------------+
-rw-r--r--  1 simon  staff  683463  ... fd44b826-....mp3
```

> 如果 `stored_name` 在数据库里有、`ls` 却没有，说明第二课的落盘路径有问题，
> 先回去修，别往下做——播放和删除都依赖这个文件。

---

## 2. 本课要动的文件与创建顺序

| # | 文件 | 动作 | 前置 | 验证 |
|---|---|---|---|---|
| 1 | `backend/src/main/java/io/tonika/track/TrackService.java` | 改：加 `get` / `audioPath` / `delete` / 搜索重载 | 无 | 编译通过 |
| 2 | `backend/src/main/java/io/tonika/track/TrackController.java` | 改：加播放 / 删除 / 搜索三个接口 | 1 | `curl` 能通 |
| 3 | `frontend/src/api/client.js` | 改：加 `searchTracks` / `deleteTrack` / `audioUrl` | 2 | 文件里能搜到 |
| 4 | `frontend/src/views/TracksView.vue` | 改：加搜索框、播放、删除 | 3 | 页面能操作 |
| 5 | （可选）`frontend/src/App.vue` | 不加也行 | — | — |

**顺序不能反**：Controller 依赖 Service 的新方法；前端依赖接口。

---

## 3. 后端：播放接口

播放的本质：浏览器向这个 URL 发 GET，后端把**文件内容**原样返回，而不是 JSON。

### 3.1 给 `TrackService` 加两个方法

打开 `backend/src/main/java/io/tonika/track/TrackService.java`，在 `latest()` 后面加：

```java
// 按 id 查一条；查不到就抛异常，交给 GlobalExceptionHandler 转成 400
public Track get(Long id) {
    // selectById 是 BaseMapper 提供的：SELECT * FROM tracks WHERE id = ?
    Track track = trackMapper.selectById(id);
    // 查不到（id 不存在）→ 主动抛，别返回 null 让上层判空
    if (track == null) {
        throw new IllegalArgumentException("记录不存在：id=" + id);
    }
    // 查到了就返回
    return track;
}

// 把"存储文件名"还原成磁盘上的绝对路径，并确认文件真的在
public Path audioPath(Track track) {
    // resolve 拼目录和文件名；toAbsolutePath 必须是绝对路径
    Path path = audioDir.resolve(track.getStoredName()).toAbsolutePath();
    // 数据库有记录但文件被手工删了 → 明确报错，别让浏览器拿到 0 字节
    if (!Files.exists(path)) {
        throw new IllegalArgumentException("文件不存在：" + path);
    }
    // 返回给 Controller 用
    return path;
}
```

### 3.2 给 `TrackController` 加播放接口

先补 import：

```java
import java.nio.charset.StandardCharsets;                  // 中文文件名的编码
import java.nio.file.Path;                                  // 文件路径
import org.springframework.core.io.FileSystemResource;      // 把磁盘文件包装成响应体
import org.springframework.core.io.Resource;                // 响应体的类型
import org.springframework.http.ContentDisposition;         // 控制 inline / attachment
import org.springframework.http.HttpHeaders;               // 响应头常量
import org.springframework.http.MediaType;                  // Content-Type
import org.springframework.http.ResponseEntity;            // 能自定义状态码和响应头
import org.springframework.web.bind.annotation.DeleteMapping;      // DELETE 映射
import org.springframework.web.bind.annotation.PathVariable;       // 取 URL 里的 {id}
```

然后在 `list()` 后面加：

```java
// GET /api/tracks/{id}/audio
// 这个接口返回音频字节，不是 JSON；前端不能走 request()，要把 URL 直接给 <audio>
@GetMapping("/{id}/audio")
public ResponseEntity<Resource> audio(@PathVariable Long id) throws IOException {

    // ① 按 id 查记录；查不到会抛 IllegalArgumentException → 全局处理器转成 400
    Track track = trackService.get(id);

    // ② 用 stored_name 拼出磁盘绝对路径，并确认文件真的还在
    Path path = trackService.audioPath(track);

    // ③ FileSystemResource 是 Spring 对"磁盘文件"的包装
    //    它实现了 Resource 接口，Spring 知道怎么把它写进响应体
    Resource resource = new FileSystemResource(path);

    // ④ 决定 Content-Type（如 audio/mpeg），浏览器据此选择播放器
    //    数据库里为空就退化成二进制流，浏览器会当文件处理而不是播放
    MediaType type = MediaType.parseMediaType(
            track.getContentType() == null ? "application/octet-stream" : track.getContentType());

    // ⑤ ResponseEntity.ok() 不是"响应对象"，而是一个建造者：
    //    它把状态码固定成 200，返回 BodyBuilder，后面才能继续链式调用
    return ResponseEntity.ok()

            // ⑥ 设置 Content-Type 响应头
            //    不设的话浏览器可能把 mp3 当文本，或者直接弹下载框
            .contentType(type)

            // ⑦ 设置 Content-Disposition，决定"页面内播放"还是"下载"
            .header(HttpHeaders.CONTENT_DISPOSITION,
                    // inline()：浏览器当前页播放；换成 attachment() 就会触发下载
                    ContentDisposition.inline()
                            // 第一个参数是文件名；第二个参数 UTF_8 让它按 RFC 5987 编码
                            // 不传编码，中文文件名要么乱码，要么被截断
                            .filename(track.getOriginalName(), StandardCharsets.UTF_8)
                            // 把 ContentDisposition 对象转成响应头需要的字符串
                            // 结果形如：inline; filename*=UTF-8''%E6%AE%8B%E6%A9%9F.mp3
                            .toString())

            // ⑧ body() 把文件放进响应体，并返回最终的 ResponseEntity<Resource>
            //    没有这一步，前面的建造者不会真正变成响应
            .body(resource);
}
```

**这段为什么这么写**：

- `ApiResponse` 是你自己的 JSON 壳；`ResponseEntity` 是 Spring 的 HTTP 响应对象，
  能控制**状态码 + 任意响应头 + 二进制响应体**，所以播放接口不能用 `ApiResponse`。
- 链式能成立，是因为 `ok()` 返回 `BodyBuilder`，`.contentType()`、`.header()` 都返回同一个建造者；
  只有 `.body()` 才返回 `ResponseEntity`。
- `inline` 和 `attachment` 的区别：`inline` 让浏览器就地播放，`attachment` 强制下载。

### 3.3 验证

重启后端，然后：

```bash
# ① 看响应头：状态 200、Content-Type 是 audio/mpeg、Content-Length 等于文件大小
curl -sI localhost:8089/api/tracks/1/audio

# ② 把音频存到本地，播放它
curl -s -o /tmp/play.mp3 localhost:8089/api/tracks/1/audio
ls -l /tmp/play.mp3
# 用系统播放器打开 /tmp/play.mp3，能出声就对了

# ③ 不存在的 id 应该报错
curl -s localhost:8089/api/tracks/999/audio
# {"code":400,"message":"记录不存在：id=999","data":null}
```

---

## 4. 后端：删除接口

删除要做两件事：**删磁盘文件** + **删数据库记录**。

### 4.1 `TrackService` 加 `delete`

```java
// 删除一条：先删文件，再删记录
public void delete(Long id) {
    // ① 先查，顺便处理"id 不存在"
    Track track = get(id);
    // ② 算出文件路径
    Path path = audioDir.resolve(track.getStoredName()).toAbsolutePath();
    try {
        // ③ deleteIfExists：存在就删，不存在不报错
        Files.deleteIfExists(path);
    } catch (IOException e) {
        // ④ 文件删不掉（权限、被占用）→ 抛异常，别继续删库
        // 用 IllegalArgumentException 是为了复用 GlobalExceptionHandler 的 400 处理
        throw new IllegalArgumentException("删除文件失败：" + path, e);
    }
    // ⑤ 文件删成功后再删数据库记录
    trackMapper.deleteById(id);
}
```

**为什么先删文件再删库**：如果先删库、文件删失败，数据库就没记录了，文件变成"孤儿"永远找不到。
反过来文件删了、库删失败，最多是"记录指向一个不存在的文件"——下次还能重试删除。

### 4.2 `TrackController` 加删除接口

```java
// DELETE /api/tracks/{id}
@DeleteMapping("/{id}")
public ApiResponse<Void> delete(@PathVariable Long id) {
    // 调 Service；失败会抛异常，被 GlobalExceptionHandler 接住
    trackService.delete(id);
    // 删除成功没有数据可返回，data 用 null（泛型 Void）
    return ApiResponse.ok(null);
}
```

### 4.3 验证

```bash
# 先找一条测试数据（记下 id 和 stored_name）
mysql -u root tonika -e "select id, stored_name from tracks order by id desc limit 1;"

# 删掉它
curl -s -X DELETE localhost:8089/api/tracks/3
# {"code":0,"message":"ok","data":null}

# 确认数据库没了
mysql -u root tonika -e "select id from tracks where id = 3;"
# Empty set

# 确认文件也没了
ls backend/storage/audio/
```

---

## 5. 后端：搜索接口

搜索就是给列表加一个可选的 `keyword` 参数：

```text
GET /api/tracks                  → 全部（最近 50 条）
GET /api/tracks?keyword=残機      → 标题或文件名包含"残機"的
```

### 5.1 `TrackService` 改造 `latest`

把原来的 `latest()` 换成带参数的重载。**保留无参版本**，内部转调：

```java
// 无参版本：查全部
public List<Track> latest() {
    return latest(null);
}

// 带关键词版本：keyword 为空就等价于查全部
public List<Track> latest(String keyword) {
    QueryWrapper<Track> q = new QueryWrapper<>();

    // 只有关键词非空才加 LIKE 条件；isBlank 能挡住 "" 和 "   "
    if (keyword != null && !keyword.isBlank()) {
        // and(...)：把括号包起来，避免和后面的条件混在一起
        // 生成：AND (title LIKE ? OR original_name LIKE ?)
        q.and(w -> w.like("title", keyword)
                    .or()
                    .like("original_name", keyword));
    }

    // 排序和条数不变
    q.orderByDesc("created_at").last("LIMIT 50");

    List<Track> list = trackMapper.selectList(q);
    System.out.println("[DEBUG] 查询 keyword=" + keyword + " 结果 " + list.size() + " 条");
    return list;
}
```

**为什么用 `and(...)` 包一层**：如果直接 `q.like("title", kw).or().like("original_name", kw)`，
后面再拼 `orderBy` 没问题；但以后再加别的 `AND` 条件时，优先级会乱。包一层括号最稳。

### 5.2 `TrackController` 的 `list` 加参数

```java
// GET /api/tracks?keyword=xxx
@GetMapping
public ApiResponse<List<Track>> list(
        // required = false：不传 keyword 也能查全部
        @RequestParam(value = "keyword", required = false) String keyword) {
    // 直接透传给 Service
    return ApiResponse.ok(trackService.latest(keyword));
}
```

### 5.3 验证

```bash
# 全部
curl -s "localhost:8089/api/tracks" | head -c 200

# 搜索（中文要 URL 编码，curl 会自动处理引号里的内容）
curl -s "localhost:8089/api/tracks?keyword=残機"

# 搜不到
curl -s "localhost:8089/api/tracks?keyword=不存在的词"
# {"code":0,"message":"ok","data":[]}
```

---

## 6. 前端：`client.js` 加三个方法

打开 `frontend/src/api/client.js`，在 `export const api` 里加：

```js
export const api = {
  ping: () => request('/ping'),

  // 列表：keyword 为空时就是全部
  listTracks: () => request('/tracks'),

  // 搜索：encodeURIComponent 把中文/空格转成 URL 安全的形式
  searchTracks: (keyword) => request(`/tracks?keyword=${encodeURIComponent(keyword)}`),

  // 上传：走 upload()，不设 Content-Type
  uploadTrack: (formData) => upload('/tracks', formData),

  // 删除：method 是 DELETE，没有请求体
  deleteTrack: (id) => request(`/tracks/${id}`, { method: 'DELETE' }),

  // 播放：返回的是"URL 字符串"，不是请求函数
  // 因为 audio 标签需要的是 src，不是 JSON
  audioUrl: (id) => `${config.apiBase}/tracks/${id}/audio`,
}
```

**注意 `audioUrl` 不是 async**：它只是拼字符串，不发请求。
`<audio :src="api.audioUrl(1)">` 时，浏览器才会去请求这个 URL。

---

## 7. 前端：`TracksView.vue` 改造

### 7.1 script 部分

在现有变量下面加：

```js
// 搜索关键词，空字符串表示不过滤
const keyword = ref('')

// 当前正在播放的记录 id；null 表示没有在播
const playingId = ref(null)
```

在 `load()` 下面加两个函数：

```js
// 搜索：有词就调 searchTracks，没词就调 listTracks
async function search() {
  error.value = ''
  try {
    // trim 去掉首尾空格，避免" " 当成有效关键词
    const kw = keyword.value.trim()
    tracks.value = kw ? await api.searchTracks(kw) : await api.listTracks()
  } catch (e) {
    error.value = e instanceof Error ? e.message : 'Unknown error'
  }
}

// 播放：点一次开始播，再点同一个就暂停/停止
function play(id) {
  // 再点正在播的那条 → 停止
  if (playingId.value === id) {
    playingId.value = null
    return
  }
  // 否则切到这条
  playingId.value = id
}

// 清空搜索：把关键词置空，再查全部
async function clearSearch() {
  keyword.value = ''
  await load()
}

// 删除：先确认，再调接口，成功刷新列表
async function remove(id) {
  // 浏览器原生确认框，返回 true/false
  if (!window.confirm('确定删除这条记录？文件也会一起删掉')) {
    return
  }
  error.value = ''
  try {
    await api.deleteTrack(id)
    // 如果删的正好在播，停止播放
    if (playingId.value === id) {
      playingId.value = null
    }
    // 重新拉列表
    await load()
  } catch (e) {
    error.value = e instanceof Error ? e.message : 'Unknown error'
  }
}
```

### 7.2 template 部分

**① 列表标题下加搜索框**：

```html
<!-- 搜索区：输入框 + 按钮；回车也能触发 -->
<div class="row search-row">
  <input
    type="text"
    v-model="keyword"
    placeholder="搜标题或文件名"
    @keyup.enter="search"
  />
  <button class="btn" @click="search">搜索</button>
  <button class="btn ghost" @click="clearSearch">清空</button>
</div>
```

**② 表格加"操作"列**：

```html
<thead>
  <tr>
    <th>#</th>
    <th>标题</th>
    <th>原始文件名</th>
    <th>大小</th>
    <th>上传时间</th>
    <th>操作</th>
  </tr>
</thead>
<tbody>
  <tr v-for="t in tracks" :key="t.id">
    <td>{{ t.id }}</td>
    <td>{{ t.title }}</td>
    <td>{{ t.originalName }}</td>
    <td>{{ sizeText(t.sizeBytes) }}</td>
    <td>{{ t.createdAt }}</td>
    <td class="ops">
      <!-- 播放/停止：同一按钮，文字随状态变 -->
      <button class="link" @click="play(t.id)">
        {{ playingId === t.id ? '停止' : '播放' }}
      </button>
      <!-- 删除：调 remove，不直接调接口 -->
      <button class="link danger" @click="remove(t.id)">删除</button>
    </td>
  </tr>
</tbody>
```

**③ 播放器（放在列表上方）**：

```html
<!-- 只有选了某条才渲染 audio；:src 绑定到那条的音频 URL -->
<audio
  v-if="playingId"
  :src="api.audioUrl(playingId)"
  controls
  autoplay
  @ended="playingId = null"
></audio>
```

**为什么用 `v-if`**：`audio` 元素没有 `src` 时也会渲染，但会显示一个空控件；
用 `v-if` 让它在没有播放目标时完全不存在。

**④ 样式**：

```css
.search-row { margin-bottom: 12px; }
.ops { white-space: nowrap; }
/* link 样式：看起来像文字链接的按钮 */
.link { border: none; background: none; color: var(--accent); cursor: pointer; padding: 0 6px; }
.link.danger { color: #b42318; }
audio { width: 100%; margin-bottom: 12px; }
```

---

## 8. 验收清单

| # | 操作 | 预期 |
|---|---|---|
| 1 | 打开 `localhost:5173/tracks` | 表格显示已有记录 |
| 2 | 点某行"播放" | 上方出现播放器并出声；再点变"停止" |
| 3 | 播放中拖动进度条 | 能跳转（说明支持 Range 或整文件已下载） |
| 4 | 点"删除" → 确定 | 行消失，`storage/audio/` 里文件也没了 |
| 5 | 搜关键词 | 只显示匹配行；清空后恢复全部 |
| 6 | 刷新页面 | 删除/新增的结果仍然存在 |

补充验证：

```bash
# 删除后数据库和文件应该同时消失
mysql -u root tonika -e "select id, title from tracks;"
ls backend/storage/audio/
```

---

## 9. 常见问题

| 现象 | 原因 | 处理 |
|---|---|---|
| 点播放没声音，Network 里 400 | id 不存在或文件被删 | 看后端终端日志里的异常消息 |
| 播放器显示 0:00 且不能播 | Content-Type 不对 | 确认库里 `content_type` 是 `audio/mpeg` |
| 中文文件名下载后乱码 | 没按 UTF-8 编码 filename | 用 `ContentDisposition...filename(name, UTF_8)` |
| 删除报 500 | 文件删失败（权限） | 看日志里的路径，手动 `ls -l` 确认权限 |
| 搜索中文没结果 | 前端没 encodeURIComponent | 用 `encodeURIComponent(kw)` |
| 搜索报 SQL 错 | 列名写错（写成 Java 字段名） | `like("title", ...)` 里必须是数据库列名 |
| 播放 404 | 代理没转发 | 检查 `vite.config.js` 的 `/api` proxy |
| 删除后列表还是旧的 | 没调 `load()` | `remove()` 里删除成功后要 `await load()` |

---

## 10. 下一课预告

第四课开始碰音频本体：

- 浏览器 `decodeAudioData` 解码成 PCM
- 算时长、画波形（canvas）
- 把时长存进数据库（新增 `V2` 迁移加 `duration_ms` 列）
- 仍然不碰 chroma

> 这一课的边界：**文件能播、能删、能搜。**
> 解码和波形放在下一课，因为它们的失败原因（采样率、声道、CORS、AudioContext 限制）
> 和本课完全不同，混在一起排错会很痛苦。
