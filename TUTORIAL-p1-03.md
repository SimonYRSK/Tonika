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
// 按主键查一条记录。查不到就抛异常，让调用方不用判 null
public Track get(Long id) {

    // selectById 是 BaseMapper 提供的方法，实际执行：
    //   SELECT id, title, original_name, ... FROM tracks WHERE id = ?
    // 找不到时返回 null，不会抛异常
    Track track = trackMapper.selectById(id);

    // 统一在这里把 null 转成有意义的异常，避免每个调用方都写判空
    // 异常会被 GlobalExceptionHandler 转成 {"code":400,...}
    if (track == null) {
        throw new IllegalArgumentException("记录不存在：id=" + id);
    }

    // 查到了，原样返回
    return track;
}

// 把数据库里的 stored_name 还原成磁盘绝对路径，并确认文件存在
public Path audioPath(Track track) {

    // resolve("abc.mp3")：在 audioDir 后面拼文件名，得到 storage/audio/abc.mp3
    // toAbsolutePath()：转成 /Users/.../backend/storage/audio/abc.mp3
    // 必须绝对路径：相对路径的基准是 JVM 工作目录，换个启动方式就找错地方
    Path path = audioDir.resolve(track.getStoredName()).toAbsolutePath();

    // 数据库有记录、磁盘文件却没了（被手工删/没挂载）→ 明确报错
    // 不检查的话，后面会把 0 字节响应发给浏览器，播放器只会显示"无法播放"
    if (!Files.exists(path)) {
        throw new IllegalArgumentException("文件不存在：" + path);
    }

    // 检查通过，把路径交给 Controller 包装成 Resource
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
// 删除一条：先删磁盘文件，再删数据库记录
public void delete(Long id) {

    // ① 复用 get()：id 不存在时它会抛 IllegalArgumentException，这里不用再判
    Track track = get(id);

    // ② 用 stored_name 拼出文件绝对路径（和播放接口同一套逻辑）
    Path path = audioDir.resolve(track.getStoredName()).toAbsolutePath();

    try {
        // ③ deleteIfExists：文件存在就删，不存在返回 false，不抛异常
        //    方法签名是 boolean deleteIfExists(Path)，这里不关心返回值
        Files.deleteIfExists(path);
    } catch (IOException e) {
        // ④ 删文件失败（权限不足、被其它进程占用）→ 抛异常并保留原始异常
        //    第二个参数 e 是 cause，堆栈里能看到真正的原因
        //    用 IllegalArgumentException 是为了复用全局处理器的 400
        throw new IllegalArgumentException("删除文件失败：" + path, e);
    }

    // ⑤ 文件删成功后才删数据库记录，执行：DELETE FROM tracks WHERE id = ?
    trackMapper.deleteById(id);
}
```

**为什么先删文件再删库**：如果先删库、文件删失败，数据库就没记录了，文件变成"孤儿"永远找不到。
反过来文件删了、库删失败，最多是"记录指向一个不存在的文件"——下次还能重试删除。

### 4.2 `TrackController` 加删除接口

```java
// DELETE /api/tracks/{id}
// 类上已有 @RequestMapping("/api/tracks")，这里只写 /{id}，拼起来才是完整 URL
@DeleteMapping("/{id}")
public ApiResponse<Void> delete(

        // @PathVariable：把 URL 里 {id} 这段取出来，转成 Long 传给方法
        // 请求 DELETE /api/tracks/3 → id = 3
        // 必须和 {id} 同名，不同名要写 @PathVariable("id")
        @PathVariable Long id) {

    // 调 Service 删文件和库；id 不存在或文件删失败都会抛异常
    // 异常由 GlobalExceptionHandler 接住，返回 code=400
    trackService.delete(id);

    // 删除成功没有数据要返回，data 传 null
    // 泛型写 Void，表示"这个响应的 data 永远是 null"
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
// 无参版本：给"查全部"的调用方留的入口
// 它直接把 null 转给下面的重载，等价于"没有关键词"
public List<Track> latest() {
    return latest(null);
}

// 带关键词版本：keyword 为 null/空 时，等价于查全部
public List<Track> latest(String keyword) {

    // QueryWrapper 本身不执行 SQL，只是"条件清单"
    // 泛型 <Track> 让编译器能检查实体类型
    QueryWrapper<Track> q = new QueryWrapper<>();

    // isBlank() 比 isEmpty() 更严："" 两者都 true；"   " 只有 isBlank 为 true
    // 用 isBlank 才不会把"只输空格"当成有效搜索
    if (keyword != null && !keyword.isBlank()) {

        // and(w -> ...)：给条件加一层括号，避免 OR 把后面的条件吞掉
        // w 是"当前这层"的 wrapper，like 生成 title LIKE '%关键词%'
        // or() 把前后两个 LIKE 用 OR 连接
        q.and(w -> w.like("title", keyword)
                    .or()
                    .like("original_name", keyword));
    }

    // orderByDesc("created_at")：按数据库列名倒序（不是 Java 字段名 createdAt）
    // last("LIMIT 50")：在 SQL 末尾追加字符串，参数原样拼接
    q.orderByDesc("created_at").last("LIMIT 50");

    // selectList(q) 这一刻才真正执行：
    //   拼 SQL → 借连接 → 查询 → 每一行映射成 Track
    List<Track> list = trackMapper.selectList(q);

    // 打印关键词和条数，方便确认"是没匹配到"还是"没发请求"
    System.out.println("[DEBUG] 查询 keyword=" + keyword + " 结果 " + list.size() + " 条");

    return list;
}
```

**为什么用 `and(...)` 包一层**：如果直接 `q.like("title", kw).or().like("original_name", kw)`，
后面再拼 `orderBy` 没问题；但以后再加别的 `AND` 条件时，优先级会乱。包一层括号最稳。

### 5.2 `TrackController` 的 `list` 加参数

```java
// GET /api/tracks 或 GET /api/tracks?keyword=xxx
// 类上的 @RequestMapping("/api/tracks") + 这里不写路径 = 就是 /api/tracks
@GetMapping
public ApiResponse<List<Track>> list(

        // @RequestParam：从 URL 的 ? 后面取值，?keyword=残機 → "残機"
        // required = false：不传这个参数时不会报 400，而是得到 null
        // 不写 required 默认是 true，前端不传就直接 400
        @RequestParam(value = "keyword", required = false) String keyword) {

    // 原样透传给 Service；keyword 为 null 时 Service 会查全部
    // 返回的 List 被包进统一响应壳（code=0）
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
// 导出"接口集合"对象，页面里通过 api.xxx() 调用
export const api = {

  // 探活：GET /api/ping
  // 箭头函数 () => ... 表示"不带参数，直接转调 request"
  ping: () => request('/ping'),

  // 列表：GET /api/tracks，不带参数就是查全部
  listTracks: () => request('/tracks'),

  // 搜索：GET /api/tracks?keyword=xxx
  // encodeURIComponent 必须加：中文、空格、&、# 直接拼进 URL 会坏掉
  // 例如 "残機 01" → "残%E6%A9%9F%2001"，后端才能正确解析
  searchTracks: (keyword) =>
    request(`/tracks?keyword=${encodeURIComponent(keyword)}`),

  // 上传：走 upload()，不是 request()
  // 因为 upload() 不设 Content-Type，把 boundary 交给浏览器生成
  uploadTrack: (formData) => upload('/tracks', formData),

  // 删除：DELETE /api/tracks/3
  // 第二个参数是 init 对象：method 指定 HTTP 方法；DELETE 不需要 body
  deleteTrack: (id) => request(`/tracks/${id}`, { method: 'DELETE' }),

  // 播放：只拼一个 URL 字符串，不发请求
  // 模板里写成 <audio :src="api.audioUrl(1)"> 时浏览器才会去下载音频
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
// 搜索关键词。ref('') 创建响应式字符串，初值空字符串
// 模板里 v-model="keyword" 会双向绑定到输入框
const keyword = ref('')

// 当前播放的记录 id。ref(null) 表示"没有在播"
// 它的值决定 <audio> 是否渲染、以及播放按钮显示"播放"还是"停止"
const playingId = ref(null)
```

在 `load()` 下面加两个函数：

```js
// 搜索：有关键词就调 searchTracks，没有就调 listTracks
async function search() {

  // 先清掉上一次的错误，避免旧错误一直挂在页面上
  error.value = ''

  try {
    // .value 是 ref 的取值方式；trim() 去掉首尾空格
    const kw = keyword.value.trim()

    // 三元运算：kw 非空 → 搜索；为空 → 查全部
    // await 等 Promise 完成，返回值是数组，直接赋给 tracks
    tracks.value = kw
      ? await api.searchTracks(kw)
      : await api.listTracks()
  } catch (e) {
    // e 可能是 Error，也可能是别的东西，所以先判断类型
    error.value = e instanceof Error ? e.message : 'Unknown error'
  }
}

// 播放：点一次开始，再点同一个就停止
function play(id) {

  // 当前正在播的就是这一条 → 把 playingId 置空
  // 模板里 <audio v-if="playingId"> 会因为 false 被整体移除，声音就停了
  if (playingId.value === id) {
    playingId.value = null
    return
  }

  // 否则切到新的一条；:src 变化后浏览器重新加载并播放
  playingId.value = id
}

// 清空搜索：关键字置空，再查一次全部
async function clearSearch() {
  keyword.value = ''
  await load()
}

// 删除：先确认，再调接口，成功后刷新列表
async function remove(id) {

  // window.confirm 是浏览器原生确认框，点"确定"返回 true，"取消"返回 false
  // 前面加 !：用户点取消 → 直接 return，不发请求
  if (!window.confirm('确定删除这条记录？文件也会一起删掉')) {
    return
  }

  // 清掉旧错误
  error.value = ''

  try {
    // 发 DELETE /api/tracks/{id}；后端会同时删文件和库
    await api.deleteTrack(id)

    // 删的如果正是当前在播的那条，停止播放
    if (playingId.value === id) {
      playingId.value = null
    }

    // 重新拉列表，让这一行从表格消失
    await load()
  } catch (e) {
    // 删除失败（id 不存在、文件删不掉）→ 显示后端返回的原因
    error.value = e instanceof Error ? e.message : 'Unknown error'
  }
}
```

### 7.2 template 部分

**① 列表标题下加搜索框**：

```html
<!-- 搜索区：输入框 + 两个按钮 -->
<div class="row search-row">

  <!-- v-model="keyword"：输入框的值和 keyword 双向绑定
       用户输入 → keyword 变；keyword 变 → 输入框内容变 -->
  <input
    type="text"
    v-model="keyword"
    placeholder="搜标题或文件名"
    @keyup.enter="search"
  />
  <!-- @keyup.enter：在输入框里按回车时触发 search，和点按钮等价 -->

  <!-- @click="search"：点击时调用 search() -->
  <button class="btn" @click="search">搜索</button>

  <!-- 清空：调 clearSearch()，把 keyword 置空并重新查全部 -->
  <button class="btn ghost" @click="clearSearch">清空</button>
</div>
```

**② 表格加"操作"列**：

```html
<!-- 表头：多了一列"操作" -->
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
  <!-- v-for：遍历 tracks，每一项叫 t；:key="t.id" 给每行唯一标识 -->
  <tr v-for="t in tracks" :key="t.id">

    <!-- {{ }} 插值：把表达式结果渲染成文本 -->
    <td>{{ t.id }}</td>
    <td>{{ t.title }}</td>
    <td>{{ t.originalName }}</td>
    <td>{{ sizeText(t.sizeBytes) }}</td>
    <td>{{ t.createdAt }}</td>

    <!-- 操作列：两个按钮 -->
    <td class="ops">

      <!-- @click="play(t.id)"：把这个 id 传给 play()
           按钮文字用三元表达式：正在播这条就显示"停止"，否则"播放" -->
      <button class="link" @click="play(t.id)">
        {{ playingId === t.id ? '停止' : '播放' }}
      </button>

      <!-- @click="remove(t.id)"：交给 remove() 做确认和请求
           模板里不直接调 api，保持"视图只负责触发" -->
      <button class="link danger" @click="remove(t.id)">删除</button>
    </td>
  </tr>
</tbody>
```

**③ 播放器（放在列表上方）**：

```html
<!-- 只有 playingId 非空时才渲染；为 null 时整个元素不存在 -->
<audio
  v-if="playingId"
  :src="api.audioUrl(playingId)"
  controls
  autoplay
  @ended="playingId = null"
></audio>
```

> HTML 注释**不能写在标签内部**（`<audio <!-- ... --> >` 是非法语法），所以上面四个属性单独说明：
>
> - `:src="api.audioUrl(playingId)"`：`:` 是 `v-bind` 简写，值按 JS 表达式求值；`playingId` 变了就重新算 URL。
> - `controls`：显示浏览器自带的播放/进度条/音量控件。
> - `autoplay`：`src` 就绪后自动播放；部分浏览器要求先有用户交互才允许出声。
> - `@ended="playingId = null"`：播完触发，把 `playingId` 置空，`v-if` 随之移除元素。

**为什么用 `v-if`**：`audio` 元素没有 `src` 时也会渲染，但会显示一个空控件；
用 `v-if` 让它在没有播放目标时完全不存在。

**④ 样式**：

```css
/* 搜索行和表格拉开 12px */
.search-row { margin-bottom: 12px; }

/* 操作列不换行，两个按钮保持在同一行 */
.ops { white-space: nowrap; }

/* 把按钮做成"文字链接"的样子：去边框、去背景、用手型光标 */
.link {
  border: none;
  background: none;
  color: var(--accent);
  cursor: pointer;
  padding: 0 6px;
}

/* 删除按钮用红色，和播放区分开 */
.link.danger { color: #b42318; }

/* 播放器占满宽度，和下方列表留出间距 */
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
