# 校园二手交易平台（trade）

> 面向校园场景的二手商品交易后端服务。买家浏览商品、收藏、下单，卖家发布商品、上传图片，AI 帮卖家一键生成商品信息。

Spring Boot 4 + MyBatis + MySQL + Redis + JWT + 阿里云 OSS + 阿里云百炼多模态大模型

---

## 一、功能模块

| 模块 | 说明 | 关键接口 |
|---|---|---|
| 用户 | 注册、登录、获取当前用户、改昵称/邮箱、换头像、改密码 | `/user/register`、`/user/login`、`/user/updatePwd` |
| 商品 | 发布、列表（分页/类目筛选/关键词搜索）、详情、改价、上下架、删除、我发布的 | `/goods`、`/goods/detail`、`/goods/status` |
| 类目 | 用户自建类目（仅创建人可改） | `/category`、`/category/detail` |
| 收藏 | 收藏/取消收藏（原子 SQL）、我的收藏 | `/favorite`、`/favorite/mine` |
| 订单 | 下单（服务端取价、防超卖）、我的订单、确认收货 | `/orders`、`/orders/confirm` |
| 秒杀 | 卖家给在售商品发起秒杀（Redis 库存置 1，30 分钟），买家抢购由 Lua 原子扣库存并防重复参与 | POST /secKill/prepare、POST /secKill/{goodsId} |
| 积分等级 | 发布、交易、签到等行为记积分流水（`point_log`）；5 档等级：Lv1 新芽 0 分、Lv2 常客 100 分、Lv3 熟手 300 分、Lv4 达人 700 分、Lv5 校园名人 1500 分；等级决定每日发布上限（3 / 5 / 8 / 12 / 20 件） | `/user/level`、`/user/point/log` |
| 每日签到 | 用 Redis BitMap 按月记签到，连签满 7 天（7 的倍数）有额外加分，可查本月签到天数 | POST `/user/sign`、GET `/user/sign/count` |
| 浏览统计 | 详情页浏览量 = MySQL 的 `view_count` + Redis 未落库增量；UV 用 HyperLogLog 按登录用户去重 | `/goods/detail`（`viewCount`、`uvCount`） |
| 浏览量回写 | 每次浏览只 `INCR` Redis 增量并记入待刷集合，后台任务每 60 秒分片批量写回 MySQL | 后台 `ViewCountSyncTask`，无对外接口 |
| 买卖互评 | 订单完成后买卖双方各评一次，可按商品 / 按用户看汇总 | POST `/review`、GET `/review/goods`、GET `/review/user` |
| 面交点与附近 | 校园面交点字典（`pickup_spot`，10 个点）；按经纬度查附近在售商品，按距离升序（Redis GEO） | GET `/spot`、GET `/goods/nearby` |
| 收货地址 | 增删改查、设为默认地址 | `/address`、`/address/list` |
| AI 识别 | 上传商品图 → 大模型看图 → 自动生成标题/描述/建议价/类目/成色 | `/ai/goods/analyze` |
| 文件上传 | 图片上传阿里云 OSS，返回公网地址 | `/upload` |


## 二、技术要点

### 1. 越权防护：SQL 里带 `create_user`

商品和类目的修改、删除都不是只按 `id` 匹配，而是 `where id = ? and create_user = ?`。
`id` 来自客户端，可以被篡改；带上 `create_user` 后，别人改你的商品**匹配不到任何行**，等于没改。

### 2. 下单防篡改 + 防超卖

- **防篡改**：下单时价格从 `goods` 表重新查，不信客户端传的 `price`。否则 1 分钱就能买走别人 150 块的东西。
- **防超卖**： update goods set status=2 where id=? and status=1（GoodsMapper.markSold），更新 0 行就抛 BusinessException 让事务回滚。这是二手商品，库存本来就是 1，靠 status 从 1 变 2 来表示“被买走”。

### 3. 改密码强制下线

登录成功后 token 存进 Redis（TTL 1 小时）。改密码时删掉 Redis 里的 token，
旧 token 立刻失效——不删的话，用户改完密码后旧 token 还能用 1 小时。

### 4. 收藏用一条 SQL 搞定

```sql
insert into favorites(user_id, goods_id)
select #{userId}, id from goods where id = #{goodsId} and status = 1
```

一条 SQL 同时完成「查商品存不存在 → 查在不在售 → 插收藏」。
如果拆成「先查再插」，中间有个时间差，商品可能刚好被别人买走。**一条 SQL 没这个缝。**

### 5. AI 识别（阿里云百炼多模态）

- 图片先传 OSS 拿公网地址，再让模型自己去拉图（比传 base64 请求体小得多）
- 用 OpenAI 兼容端点 + `RestClient`，不用官方 SDK，减少依赖
- 大模型返回的是**文本**不是 JSON，所以要剥掉 ` ```json ` 包裹再解析
- 价格字段模型可能返回 `"150元"`，用正则提取数字
- **降级**：AI 挂了不让整个发布流程崩溃，提示用户手动填写

### 6. 统一返回体 + 全局异常处理

`Result<T>` 统一包装，`code` 与 HTTP 状态码保持一致。
业务层用 `throw new BusinessException("原因")`，由 `GlobalExceptionHandler` 按异常类型分派状态码，
避免「同一个错误两种状态码」导致前端没法统一判断。

### 7. 浏览量并发回写：Redis 增量 + 定时分片批量落库

- **写路径**：每次打开详情，`INCR goods:view:<id>` 记一笔增量，`SADD goods:view:dirty <id>` 把该商品放进待刷集合，不直接写 MySQL。页面拿到的是「MySQL 的 `view_count` + Redis 当前增量」，刷库把 key 扣回 0 后不会从 1 重新累计。
- **回写任务**：`ViewCountSyncTask` 用 `@Scheduled(fixedDelay = 60_000)` 每隔 60 秒（从上一轮跑完开始计时）扫描 `goods:view:dirty`，每 200 个 id 分一片，交给专用线程池执行（核心 2、最大 4、有界队列 100、满了直接拒绝）。每片先用一段 Lua 原子地取走并扣减增量（TAKE），再用一条 `UPDATE ... CASE WHEN` 批量累加进 MySQL；写成功后用第二段 Lua 判断该 id 是留在 dirty（取走后又有新浏览）还是移出。
- **失败与边界**：任一步抛异常就把本片已取走的增量逐个加回 Redis（`restore`），dirty 没被移出，下一轮重试；被线程池拒绝的分片没有取走任何增量，同样下一轮重来；`future.get()` 等全部分片跑完才返回，避免上一轮没完下一轮又进来；商品被删时清掉它的计数 key 并从 dirty 移除。
- **局限**：取走增量后、写库前进程挂掉，这一笔会丢（没有本地消息表或 WAL 兜底）；目前只有 `log.error`，没有指标埋点。

### 8. Redis 数据结构选型（签到 / UV / 附近）

- **签到用 BitMap**：`sign:<userId>:<yyyyMM>` 按月一张位图，签到第几天就置第几位，`GETBIT` 判今天签没签、`BITCOUNT` 数本月签到天数；连签天数另存 `sign:streak:<userId>`（Hash，字段 `count`、`lastDate`，40 天过期）。
- **UV 用 HyperLogLog**：`goods:uv:<goodsId>` 按登录用户 id 去重，`PFCOUNT` 拿估算值（固定占用约 12KB，标准误差约 0.81%）；游客没有 userId，不计入 UV，所以这个数是「登录用户去重数」。
- **附近闲置用 GEO**：商品带面交点经纬度写入 `geo:goods`，附近查询用 `GEOSEARCH`；本地 Redis 是 5.0.14 不认这条命令，代码捕获异常后自动回退 `GEORADIUS`。Redis 重启或清空后 GEO 数据会没了，`GeoWarmupRunner` 在启动时按数据库里的在售商品重新预热。

## 三、项目结构

```
src/main/java/com/example/trade/
├── controller/     # 接口层，只接收参数、返回 JSON
├── service/        # 业务接口
│   └── impl/       # 业务实现，核心逻辑在这层
├── mapper/         # MyBatis Mapper 接口
├── entity/         # 实体类
├── conf/         # 配置类
├── except/         # 业务异常 + 全局异常处理器
├── interceptors/   # 登录拦截器
├── task/           # 定时任务：ViewCountSyncTask（浏览量回写）、GeoWarmupRunner（GEO 预热）
└── utils/          # 工具类（JWTUtil、ThreadLocalUtil、RedisKeys）
```

分层原则：**Controller 薄、Service 厚、Mapper 最薄。**
判断「能不能做」「该谁做」放 Service，判断「数据长什么样」放 Entity。

## 四、环境要求

- JDK 17+
- Maven 3.9+
- MySQL 8.0+
- Redis 5.0+（`GEOSEARCH` 需要 6.2+，低版本会自动回退 `GEORADIUS`，附近查询仍可用）

## 五、本地运行

### 1. 建库导表

```bash
mysql -uroot -p < src/main/resources/db/schema.sql
```

`src/main/resources/db/` 下有 3 个脚本：

| 脚本 | 用途 |
|---|---|
| `schema.sql` | 新建 `trade` 库并建全部 **9 张表**：`user`、`category`、`goods`、`orders`、`favorites`、`address`，以及 v2 新增的 `pickup_spot`、`point_log`、`review`；并初始化 5 个类目和 10 个面交点（幂等，可重复执行） |
| `migration-v2.sql` | 已有老库（只有前 6 张表）升级到 v2 用，只执行一次：加 `user.points`、`goods` 的面交点三列，建 `pickup_spot` / `point_log` / `review` 三张表，初始化面交点字典 |
| `seed-data.sql` | 演示用种子数据，可重复执行：覆盖 `category`、`goods`、`orders`、`favorites`、`address`、`point_log`、`review`；**不新增 `user` 行**，只按积分流水回填现有用户的 `points` |

### 2. 配置环境变量

| 环境变量 | 说明 | 是否必需 |
|---|---|---|
| `DB_USERNAME` | MySQL 用户名，默认 `root` | 否 |
| `DB_PASSWORD` | MySQL 密码，默认 `000000` | 否 |
| `ALIYUN_OSS_ID` | 阿里云 OSS AccessKeyId | 上传图片需要 |
| `ALIYUN_OSS_SECRET` | 阿里云 OSS AccessKeySecret | 上传图片需要 |
| `DASHSCOPE_API_KEY` | 百炼 API Key | AI 识别需要 |

> 不配 OSS / 百炼 也能启动，**只是对应功能不可用**（应用不会因为缺密钥而启动失败）。

### 3. 启动

```bash
mvn spring-boot:run
```

服务默认监听 `8080`。

## 六、接口一览

- 共 **11 个 Controller、44 个接口映射**，按模块分：`/user`（含注册登录、积分等级、签到、积分流水）、`/goods`（含详情、附近）、`/category`、`/favorite`、`/orders`、`/address`、`/secKill`、`/review`、`/spot`、`/ai`、`/upload`。
- 每个接口的入参、响应与错误码见 `docs/api.md`（v2 新增接口在第 14—18 节）。
- 带鉴权的接口需要在请求头携带：

```
Authorization: <token>
```

## 七、说明

- 本项目为后端服务，未包含前端界面
- 测试类位于 `src/test/`，共 8 个测试类，覆盖鉴权规则、Mapper 绑定、秒杀与并发、浏览量回写、核心业务流程（`SecKillStressTest` 是压测类，默认跳过）
