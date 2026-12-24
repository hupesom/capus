# Trade API 文档

> 项目：校园二手交易平台后端
> Base URL：`http://localhost:8080`
> 文档版本：2026-12-22（v2：积分等级 / 签到 / UV / 互评 / GEO 附近）

---

## 1. 基本约定

### 1.1 数据格式

- JSON 接口使用：`application/json`
- 表单接口使用：`application/x-www-form-urlencoded`
- 文件上传使用：`multipart/form-data`
- 时间格式示例：`2026-11-14T10:30:00`

### 1.2 登录认证

需要登录的接口必须带请求头：

```http
Authorization: Bearer <token>
```

当前后端也兼容不带 `Bearer` 的原始 token，但前端统一使用 Bearer 格式。

### 1.3 参数位置说明

- Controller 参数带 `@RequestBody`：参数放在 JSON 请求体
- Controller 参数没有 `@RequestBody`：参数通常放在 query/form
- `MultipartFile` 参数：参数放在 `multipart/form-data`

例如登录接口当前使用表单参数：

```http
POST /user/login
Content-Type: application/x-www-form-urlencoded

username=testuser1&password=123456
```

### 1.4 统一响应格式

所有接口统一返回：

```json
{
  "code": 0,
  "message": "操作成功",
  "data": null
}
```

字段说明：

| 字段 | 类型 | 说明 |
|---|---|---|
| code | number | 0 表示成功，其他值表示失败 |
| message | string | 给用户看的提示 |
| data | any | 业务数据，可能为 null |

### 1.5 分页响应格式

分页接口的 `data`：

```json
{
  "total": 20,
  "items": []
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| total | number | 总记录数 |
| items | array | 当前页数据 |

### 1.6 常见错误

| HTTP 状态码 | code | 说明 |
|---|---|---|
| 200 | 0 | 成功 |
| 400 | 400 | 参数错误或业务错误 |
| 401 | 401 | 未登录或 token 失效 |
| 404 | 404 | 接口不存在 |
| 405 | 405 | 请求方法错误 |
| 500 | 500 | 服务端异常 |

错误示例：

```json
{
  "code": 400,
  "message": "商品不存在或已下架",
  "data": null
}
```

---

## 2. 数据模型

### 2.1 User 用户

| 字段 | 类型 | 说明 |
|---|---|---|
| id | number | 用户 ID |
| username | string | 用户名 |
| password | string | 密码哈希，接口不会返回 |
| nickname | string | 昵称 |
| email | string | 邮箱 |
| userPic | string | 头像地址 |
| createTime | string | 创建时间 |
| updateTime | string | 更新时间 |

### 2.2 Goods 商品

| 字段 | 类型 | 说明 |
|---|---|---|
| id | number | 商品 ID |
| title | string | 商品标题 |
| description | string | 商品描述 |
| price | number | 售价 |
| originalPrice | number | 原价 |
| coverImg | string | 商品主图地址 |
| categoryId | number | 类目 ID |
| sellerId | number | 卖家 ID，服务端设置 |
| status | number | 1 在售，2 已售出，3 已下架，4 待审核 |
| viewCount | number | 浏览量 |
| createUser | number | 发布人 ID，服务端设置 |
| createTime | string | 创建时间 |
| updateTime | string | 更新时间 |

### 2.3 Orders 订单

| 字段 | 类型 | 说明 |
|---|---|---|
| id | number | 订单 ID |
| orderNo | string | 订单号 |
| buyerId | number | 买家 ID |
| sellerId | number | 卖家 ID |
| goodsId | number | 商品 ID |
| price | number | 成交价 |
| status | number | 1 待确认，2 已完成，3 已取消 |
| createTime | string | 创建时间 |
| updateTime | string | 更新时间 |

### 2.4 Address 地址

| 字段 | 类型 | 说明 |
|---|---|---|
| id | number | 地址 ID |
| userId | number | 用户 ID，服务端设置 |
| receiver | string | 联系人 |
| phone | string | 联系电话 |
| address | string | 地址或面交地点 |
| isDefault | number | 0 普通地址，1 默认地址 |
| createTime | string | 创建时间 |
| updateTime | string | 更新时间 |

### 2.5 Category 类目

| 字段 | 类型 | 说明 |
|---|---|---|
| id | number | 类目 ID |
| categoryName | string | 类目名称 |
| categoryAlias | string | 类目别名 |
| createUser | number | 创建人 ID |
| createTime | string | 创建时间 |
| updateTime | string | 更新时间 |

### 2.6 FavoriteItem 收藏项

| 字段 | 类型 | 说明 |
|---|---|---|
| id | number | 收藏记录 ID |
| goodsId | number | 商品 ID |
| title | string | 商品标题 |
| description | string | 商品描述 |
| price | number | 商品价格 |
| coverImg | string | 商品图片 |
| goodsStatus | number | 商品状态 |
| createTime | string | 收藏时间 |

### 2.7 AiSuggestion AI 识别结果

| 字段 | 类型 | 说明 |
|---|---|---|
| title | string | 建议商品标题 |
| description | string | 建议商品描述 |
| price | number | 建议售价 |
| categoryName | string | 建议类目名称 |
| condition | string | 成色判断 |
| rawText | string | AI 原始返回文本 |

---

## 3. 用户接口

### 3.1 注册

```http
POST /user/register
Content-Type: application/x-www-form-urlencoded
```

是否需要登录：否

#### 请求参数

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| username | string | 是 | 用户名，5~16 位 |
| password | string | 是 | 密码，5~16 位 |

#### 请求示例

```http
POST /user/register
Content-Type: application/x-www-form-urlencoded

username=testuser1&password=123456
```

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": null
}
```

#### 失败响应

```json
{
  "code": 400,
  "message": "用户已存在",
  "data": null
}
```

---

### 3.2 登录

```http
POST /user/login
Content-Type: application/x-www-form-urlencoded
```

是否需要登录：否

#### 请求参数

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| username | string | 是 | 用户名，5~16 位 |
| password | string | 是 | 密码，5~16 位 |

#### 请求示例

```http
POST /user/login
Content-Type: application/x-www-form-urlencoded

username=testuser1&password=123456
```

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": "eyJhbGciOiJIUzI1NiJ9..."
}
```

`data` 是 JWT token，有效期 1 小时。

#### 失败响应

```json
{
  "code": 400,
  "message": "用户名或密码错误",
  "data": null
}
```

---

### 3.3 获取当前用户

```http
GET /user/userInfo
Authorization: Bearer <token>
```

是否需要登录：是

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": {
    "id": 1,
    "username": "testuser1",
    "nickname": "测试用户",
    "email": "test@example.com",
    "userPic": "https://example.com/avatar.jpg",
    "createTime": "2026-11-14T10:30:00",
    "updateTime": "2026-11-14T10:30:00"
  }
}
```

`password` 字段不会返回。

---

### 3.4 修改个人资料

```http
PUT /user/update
Authorization: Bearer <token>
Content-Type: application/json
```

是否需要登录：是

#### 请求体

```json
{
  "nickname": "新昵称",
  "email": "new@example.com"
}
```

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| nickname | string | 是 | 1~10 个字符 |
| email | string | 否 | 合法邮箱 |

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": null
}
```

---

### 3.5 修改头像

```http
PATCH /user/updateAvatar
Authorization: Bearer <token>
Content-Type: application/json
```

旧路径别名：

```http
PATCH /user/updateA
```

是否需要登录：是

#### 请求体

```json
{
  "avatarUrl": "https://example.com/avatar.jpg"
}
```

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": null
}
```

---

### 3.6 修改密码

```http
PATCH /user/updatePwd
Authorization: Bearer <token>
Content-Type: application/json
```

是否需要登录：是

#### 请求体

```json
{
  "old_pwd": "123456",
  "new_pwd": "654321",
  "re_pwd": "654321"
}
```

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| old_pwd | string | 是 | 原密码 |
| new_pwd | string | 是 | 新密码，5~16 位 |
| re_pwd | string | 是 | 确认新密码 |

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": null
}
```

修改成功后当前 token 会失效，需要重新登录。

---

## 4. 商品接口

### 4.1 商品列表

```http
GET /goods
```

是否需要登录：否

#### 查询参数

| 参数 | 类型 | 必填 | 默认值 | 说明 |
|---|---|---|---|---|
| pageNum | number | 否 | 1 | 页码，最小 1 |
| pageSize | number | 否 | 10 | 每页数量，最大 50 |
| categoryId | number | 否 | 无 | 类目 ID |
| status | number | 否 | 无 | 商品状态 |
| keyword | string | 否 | 无 | 标题或描述关键词 |

#### 请求示例

```http
GET /goods?pageNum=1&pageSize=10&categoryId=1&status=1&keyword=自行车
```

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": {
    "total": 1,
    "items": [
      {
        "id": 1,
        "title": "二手自行车",
        "description": "九成新",
        "price": 150.00,
        "originalPrice": 300.00,
        "coverImg": "https://example.com/a.jpg",
        "categoryId": 1,
        "sellerId": 1,
        "status": 1,
        "viewCount": 20,
        "createUser": 1,
        "createTime": "2026-11-14T10:30:00",
        "updateTime": "2026-11-14T10:30:00"
      }
    ]
  }
}
```

> 当前 `status` 不传时会查询所有状态。若前端只展示在售商品，应传 `status=1`。

---

### 4.2 商品详情

```http
GET /goods/detail?id=1
```

是否需要登录：否

#### 查询参数

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| id | number | 是 | 商品 ID |

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": {
    "id": 1,
    "title": "二手自行车",
    "description": "九成新",
    "price": 150.00,
    "originalPrice": 300.00,
    "coverImg": "https://example.com/a.jpg",
    "categoryId": 1,
    "sellerId": 1,
    "status": 1,
    "viewCount": 21,
    "createUser": 1,
    "createTime": "2026-11-14T10:30:00",
    "updateTime": "2026-11-14T10:30:00"
  }
}
```

#### 失败响应

```json
{
  "code": 400,
  "message": "商品不存在或已下架",
  "data": null
}
```

---

### 4.3 发布商品

```http
POST /goods
Authorization: Bearer <token>
Content-Type: application/json
```

是否需要登录：是

#### 请求体

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| title | string | 是 | 商品标题 |
| description | string | 否 | 商品描述 |
| price | number | 是 | 售价，大于 0 |
| originalPrice | number | 否 | 原价 |
| coverImg | string | 否 | 商品图片地址 |
| categoryId | number | 是 | 类目 ID |

```json
{
  "title": "二手自行车",
  "description": "九成新，可小刀",
  "price": 150.00,
  "originalPrice": 300.00,
  "coverImg": "https://example.com/a.jpg",
  "categoryId": 1
}
```

以下字段由服务端设置，前端不要传：

```text
id
sellerId
status
viewCount
createUser
createTime
updateTime
```

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": null
}
```

---

### 4.4 修改商品

```http
PUT /goods
Authorization: Bearer <token>
Content-Type: application/json
```

是否需要登录：是

#### 请求体

```json
{
  "id": 1,
  "title": "二手自行车",
  "description": "九成新",
  "price": 140.00,
  "originalPrice": 300.00,
  "coverImg": "https://example.com/a.jpg",
  "categoryId": 1
}
```

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| id | number | 是 | 商品 ID |
| title | string | 是 | 商品标题 |
| price | number | 是 | 售价 |
| categoryId | number | 是 | 类目 ID |

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": null
}
```

---

### 4.5 修改商品状态

```http
PATCH /goods/status?id=1&status=3
Authorization: Bearer <token>
```

是否需要登录：是

#### 查询参数

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| id | number | 是 | 商品 ID |
| status | number | 是 | 1 上架，3 下架 |

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": null
}
```

---

### 4.6 删除商品

```http
DELETE /goods?id=1
Authorization: Bearer <token>
```

是否需要登录：是

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": null
}
```

---

### 4.7 我的商品

```http
GET /goods/mine?pageNum=1&pageSize=10
Authorization: Bearer <token>
```

是否需要登录：是

#### 查询参数

| 参数 | 类型 | 必填 | 默认值 |
|---|---|---|---|
| pageNum | number | 否 | 1 |
| pageSize | number | 否 | 10 |

返回格式和商品列表相同。

---

## 5. 类目接口

### 5.1 类目列表

```http
GET /category
```

是否需要登录：否

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": [
    {
      "id": 1,
      "categoryName": "教材教辅",
      "categoryAlias": "jc",
      "createUser": 1,
      "createTime": "2026-11-14T10:30:00",
      "updateTime": "2026-11-14T10:30:00"
    }
  ]
}
```

---

### 5.2 类目详情

```http
GET /category/detail?id=1
Authorization: Bearer <token>
```

是否需要登录：是

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": {
    "id": 1,
    "categoryName": "教材教辅",
    "categoryAlias": "jc",
    "createUser": 1,
    "createTime": "2026-11-14T10:30:00",
    "updateTime": "2026-11-14T10:30:00"
  }
}
```

---

### 5.3 新增类目

```http
POST /category
Authorization: Bearer <token>
Content-Type: application/x-www-form-urlencoded
```

是否需要登录：是

#### 请求参数

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| categoryName | string | 是 | 类目名称，最多 50 字符 |
| categoryAlias | string | 是 | 类目别名，最多 50 字符 |

#### 请求示例

```http
POST /category
Authorization: Bearer <token>
Content-Type: application/x-www-form-urlencoded

categoryName=数码配件&categoryAlias=sm
```

---

### 5.4 修改类目

```http
PUT /category
Authorization: Bearer <token>
Content-Type: application/json
```

是否需要登录：是

#### 请求体

```json
{
  "id": 1,
  "categoryName": "教材教辅",
  "categoryAlias": "jc"
}
```

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": null
}
```

---

### 5.5 删除类目

```http
DELETE /category?id=1
Authorization: Bearer <token>
```

是否需要登录：是

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": null
}
```

---

## 6. 收藏接口

### 6.1 收藏商品

```http
POST /favorite?goodsId=1
Authorization: Bearer <token>
```

是否需要登录：是

#### 查询参数

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| goodsId | number | 是 | 商品 ID |

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": null
}
```

#### 失败响应

```json
{
  "code": 400,
  "message": "商品不存在或已下架，无法收藏",
  "data": null
}
```

---

### 6.2 取消收藏

```http
DELETE /favorite?goodsId=1
Authorization: Bearer <token>
```

是否需要登录：是

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": null
}
```

---

### 6.3 我的收藏

```http
GET /favorite/mine?pageNum=1&pageSize=10
Authorization: Bearer <token>
```

是否需要登录：是

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": {
    "total": 1,
    "items": [
      {
        "id": 1,
        "goodsId": 1,
        "title": "二手自行车",
        "description": "九成新",
        "price": 150.00,
        "coverImg": "https://example.com/a.jpg",
        "goodsStatus": 1,
        "createTime": "2026-11-14T10:30:00"
      }
    ]
  }
}
```

---

## 7. 订单接口

### 7.1 创建订单

```http
POST /orders
Authorization: Bearer <token>
Content-Type: application/json
```

是否需要登录：是

#### 请求体

```json
{
  "goodsId": 1
}
```

前端只需要传 `goodsId`。价格、买家、卖家、订单号由服务端设置。

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": null
}
```

#### 常见失败

```json
{
  "code": 400,
  "message": "不能购买自己发布的商品",
  "data": null
}
```

```json
{
  "code": 400,
  "message": "手慢了，该商品已被其他买家买走",
  "data": null
}
```

---

### 7.2 我的订单

```http
GET /orders/mine?role=buy&pageNum=1&pageSize=10
Authorization: Bearer <token>
```

是否需要登录：是

#### 查询参数

| 参数 | 类型 | 必填 | 默认值 | 说明 |
|---|---|---|---|---|
| role | string | 否 | buy | `buy` 我买的，`sell` 我卖的 |
| pageNum | number | 否 | 1 | 页码 |
| pageSize | number | 否 | 10 | 每页数量 |

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": {
    "total": 1,
    "items": [
      {
        "id": 1,
        "orderNo": "20261114103000abcdef12",
        "buyerId": 2,
        "sellerId": 1,
        "goodsId": 1,
        "price": 150.00,
        "status": 1,
        "createTime": "2026-11-14T10:30:00",
        "updateTime": "2026-11-14T10:30:00"
      }
    ]
  }
}
```

---

### 7.3 确认收货或取消订单

```http
PATCH /orders/confirm?id=1&status=2
Authorization: Bearer <token>
```

是否需要登录：是

#### 查询参数

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| id | number | 是 | 订单 ID |
| status | number | 是 | 2 确认收货，3 取消订单 |

规则：

- 只有待确认状态 `status=1` 的订单可以操作
- 确认收货只能由买家操作
- 取消订单可以由买家或卖家操作

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": null
}
```

---

## 8. 地址接口


### 8.1 新增地址

```http
POST /address
Authorization: Bearer <token>
Content-Type: application/json
```

是否需要登录：是

#### 请求体

```json
{
  "receiver": "张三",
  "phone": "13800000000",
  "address": "学校东门",
  "isDefault": 1
}
```

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| receiver | string | 是 | 联系人 |
| phone | string | 是 | 电话 |
| address | string | 是 | 地址 |
| isDefault | number | 否 | 0 普通，1 默认 |

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": null
}
```

---

### 8.2 地址列表

```http
GET /address/list
Authorization: Bearer <token>
```

是否需要登录：是

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": {
    "total": 1,
    "items": [
      {
        "id": 1,
        "userId": 1,
        "receiver": "张三",
        "phone": "13800000000",
        "address": "学校东门",
        "isDefault": 1,
        "createTime": "2026-11-14T10:30:00",
        "updateTime": "2026-11-14T10:30:00"
      }
    ]
  }
}
```

---

### 8.3 地址详情

```http
GET /address/detail?id=1
Authorization: Bearer <token>
```

是否需要登录：是

---

### 8.4 修改地址

```http
PUT /address/update
Authorization: Bearer <token>
Content-Type: application/json
```

是否需要登录：是

#### 请求体

```json
{
  "id": 1,
  "receiver": "李四",
  "phone": "13900000000",
  "address": "学校西门"
}
```

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": null
}
```

---

### 8.5 删除地址

```http
DELETE /address?id=1
Authorization: Bearer <token>
```

是否需要登录：是

---

### 8.6 设置默认地址

```http
PATCH /address/default?id=1
Authorization: Bearer <token>
```

是否需要登录：是

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": null
}
```

---

## 9. 文件上传接口

### 9.1 上传图片

```http
POST /upload
Authorization: Bearer <token>
Content-Type: multipart/form-data
```

是否需要登录：是

#### 表单字段

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| file | file | 是 | 图片文件 |

限制：

- 最大 5MB
- 支持 `.jpg`、`.jpeg`、`.png`、`.gif`、`.webp`、`.bmp`

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": "https://bucket.example.com/xxxxx.jpg"
}
```

---

## 10. AI 商品识别接口

### 10.1 上传图片并识别

```http
POST /ai/goods/analyze
Authorization: Bearer <token>
Content-Type: multipart/form-data
```

是否需要登录：是

#### 表单字段

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| file | file | 是 | 商品图片 |

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": {
    "title": "二手机械键盘",
    "description": "黑色机械键盘，九成新",
    "price": 120.00,
    "categoryName": "电子设备",
    "condition": "九成新",
    "rawText": "..."
  }
}
```

### 10.2 通过图片 URL 识别

```http
POST /ai/goods/analyze/url?imageUrl=https://example.com/a.jpg
Authorization: Bearer <token>
```

是否需要登录：是

#### 查询参数

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| imageUrl | string | 是 | 可访问的 http/https 图片地址 |

---

## 11. 秒杀接口

### 11.1 初始化秒杀

```http
POST /secKill/prepare?goodsId=1
Authorization: Bearer <token>
```

是否需要登录：是

只有商品发布者可以初始化自己商品的秒杀。

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": null
}
```

---

### 11.2 参与秒杀

```http
POST /secKill/1
Authorization: Bearer <token>
```

是否需要登录：是

路径参数：

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| goodsId | number | 是 | 商品 ID |

#### 成功响应

```json
{
  "code": 0,
  "message": "操作成功",
  "data": "20261114103000abcdef12"
}
```

`data` 是订单号。

#### 失败响应

```json
{
  "code": 400,
  "message": "已经参与过这次秒杀了",
  "data": null
}
```

---

## 12. 前端调用建议

前端统一封装一个请求方法，自动处理：

1. Base URL
2. `Content-Type`
3. `Authorization: Bearer <token>`
4. HTTP 状态码
5. `body.code`
6. 401 跳转登录页

推荐调用顺序：

```text
POST /user/login
-> 保存 token
-> GET /goods
-> GET /goods/detail
-> POST /goods
-> POST /favorite
-> POST /orders
```

---

## 13. 文档维护规则

每次修改后端接口后，必须同步更新本文档：

- 新增接口：补一节
- 修改字段：更新字段表
- 修改返回结构：更新示例
- 修改错误提示：更新错误示例
- 修改登录要求：更新“是否需要登录”

不要只改 Controller 不改文档。

---

# v2 新增接口（2026-12-22：积分等级 / 签到 / UV / 互评 / GEO 附近）

> 数据库变更见 `src/main/resources/db/migration-v2.sql`，示例数据见 `src/main/resources/db/seed-data.sql`。

## 14. 积分与等级（需登录）

`user` 表新增 `points`（积分，默认 0），等级不落库，由积分实时换算（`LevelService`）：Lv1 新芽（0-99）、Lv2 常客（100-299）、Lv3 熟手（300-699）、Lv4 达人（700-1499）、Lv5 校园名人（≥1500）。`GET /user/userInfo` 返回里新增 `points`、`level`、`levelName`。

### 14.1 查询我的等级信息

- `GET /user/level`（需登录）
- 返回示例：

```json
{"code":0,"message":"操作成功","data":{"userId":19,"points":177,"level":2,"levelName":"Lv2 常客","nextLevelPoints":300,"dailyPublishLimit":5,"todayPublished":0}}
```

### 14.2 积分流水分页

- `GET /user/point/log?pageNum=1&pageSize=10`（需登录）
- 返回 `PointLog` 分页：`id`、`userId`、`delta`（正加负减）、`reason`（sign / review / trade 等）、`refId`、`createTime`。

### 14.3 每日发布上限（等级权益之一）

- `POST /goods` 时服务端按等级检查当天已发布数量：Lv1 3 件、Lv2 5 件、Lv3 8 件、Lv4 12 件、Lv5 20 件（`LevelServiceImpl.PUBLISH_LIMITS`）。
- 超限返回 `code=400`，message 形如「今日发布已达上限：Lv1 新芽 每天最多发布 3 件，明天再来或提升等级」。

## 15. 每日签到（需登录，Redis BitMap）

- 签到 key：`sign:{userId}:{yyyyMM}`，位偏移 = 当月第几天-1。
- `POST /user/sign`：首次签到 +1 分；重复签到返回 `400 今天已经签到过了`；连签每满 7 天额外 +5 分。
  - 返回：`{"signedToday":true,"pointsGained":1,"streak":1,"monthSignDays":1}`
- `GET /user/sign/count`：返回 `{"month":"2026-12","monthSignDays":1,"streak":1,"signedToday":true}`

## 16. 商品浏览 UV（HyperLogLog）

- `GET /goods/detail?id=1001`：登录用户访问时向 `goods:uv:<id>` 执行 `PFADD`（按 userId 去重，游客不计入）。
- 返回的 `Goods` 新增非表字段 `uvCount`（`PFCOUNT` 估算值，Long）。

## 17. 买卖互评（提交需登录，查询公开）

`review` 表：`id`、`order_id`、`goods_id`、`reviewer_id`、`reviewee_id`、`role`（1=买家评卖家，2=卖家评买家）、`rating`（1-5）、`content`、`create_time`。

### 17.1 提交评价

- `POST /review`（需登录），body：`{"orderId":5,"rating":5,"content":"交易顺利"}`
- 服务端按订单推导角色与被评人：订单的 buyer 提交 → 评 seller（role=1）；订单的 seller 提交 → 评 buyer（role=2）。
- 订单不存在/非本人/非已完成订单 → `400 无权评价该订单`；同一订单同一角色重复评价 → `400`。
- 提交成功后按评分给被评人加积分并写 `point_log`。

### 17.2 某商品收到的评价

- `GET /review/goods?id=1006&pageNum=1&pageSize=10`（公开）

### 17.3 某用户收到的评价汇总

- `GET /review/user?id=21&pageNum=1&pageSize=10`（公开）
- 返回：`{"userId":21,"count":2,"avgRating":4.0,"page":{...}}`

## 18. 校园面交点字典与附近闲置（公开）

- 新表 `pickup_spot`：`id`、`name`（唯一）、`longitude`、`latitude`、`create_time`。
- `GET /spot`：返回全部面交点（发布商品时选点用）。
- `goods` 新增 `pickup_spot`（名称）、`longitude`、`latitude`；发布/编辑商品只传 `pickupSpot` 名称，服务端从字典换算经纬度并覆盖客户端传值，同时写入 Redis GEO `geo:goods`。
- `GET /goods/nearby`：参数三选一组合：
  - `spot=图书馆南门`（按面交点名称取中心点），或
  - `lng=110.004&lat=27.568`（直接传中心点）
  - 其余可选：`radiusKm`（默认 2，范围 0-50）、`categoryId`、`pageNum`、`pageSize`
- 返回 `PageBean<NearbyGoods>`，按距离升序，只含在售商品；`NearbyGoods` 字段：`id`、`title`、`price`、`coverImg`、`categoryId`、`pickupSpot`、`sellerId`、`distanceKm`（公里，两位小数）。
- 实现注意：本机 Redis 为 5.0.14，不支持 `GEOSEARCH`（6.2+）；`GeoServiceImpl.search` 先试 GEOSEARCH，失败自动回退 `GEORADIUS`。距离取 `getDistance().getValue()`，不要用 `getNormalizedValue()`（会除以地球半径 6378.137）。
- 服务启动时 `GeoWarmupRunner` 将数据库中在售商品坐标补写进 `geo:goods`，并清掉非在售商品成员。