-- ============================================================
-- 校园二手交易平台 数据库建表脚本（v2：积分等级 / 签到 / UV / 互评 / GEO）
-- 用法：mysql -uroot -p < schema.sql
-- 生成时间：2026-10-27（2026-11-12 修订：订单补索引、类目初始化改为幂等）
--           2026-12-22 修订：加 user.points、goods 面交点三列、pickup_spot / point_log / review 三张新表
-- ============================================================

CREATE DATABASE IF NOT EXISTS `trade` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE `trade`;

-- ---------- 用户表 ----------
CREATE TABLE IF NOT EXISTS `user` (
  `id` int unsigned NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `username` varchar(20) NOT NULL COMMENT '用户名',
  `password` varchar(60) NOT NULL COMMENT 'BCrypt 密码哈希',
  `nickname` varchar(10) DEFAULT '' COMMENT '昵称',
  `email` varchar(128) DEFAULT '' COMMENT '邮箱',
  `user_pic` varchar(1000) DEFAULT '' COMMENT '头像',
  `points` int NOT NULL DEFAULT 0 COMMENT '积分（等级由积分实时换算，不单独存列）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_username` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户表';

-- ---------- 商品类目表 ----------
CREATE TABLE IF NOT EXISTS `category` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `category_name` varchar(50) NOT NULL COMMENT '类目名称',
  `category_alias` varchar(50) NOT NULL COMMENT '类目别名',
  `create_user` int NOT NULL COMMENT '创建人id',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- ---------- 商品表 ----------
CREATE TABLE IF NOT EXISTS `goods` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `title` varchar(100) NOT NULL COMMENT '商品标题',
  `description` text COMMENT '商品描述',
  `price` decimal(10,2) NOT NULL COMMENT '售价',
  `original_price` decimal(10,2) DEFAULT NULL COMMENT '原价/参考价',
  `cover_img` varchar(500) DEFAULT NULL COMMENT '商品主图(OSS地址)',
  `pickup_spot` varchar(50) DEFAULT NULL COMMENT '面交点名称（对应 pickup_spot.name）',
  `longitude` decimal(10,7) DEFAULT NULL COMMENT '面交点经度（写入 Redis GEO 用）',
  `latitude` decimal(10,7) DEFAULT NULL COMMENT '面交点纬度（写入 Redis GEO 用）',
  `category_id` bigint NOT NULL COMMENT '类目id',
  `seller_id` int NOT NULL COMMENT '卖家id',
  `status` tinyint NOT NULL DEFAULT '1' COMMENT '1在售 2已售出 3已下架 4待审核',
  `view_count` int NOT NULL DEFAULT '0' COMMENT '浏览量(PV)',
  `create_user` int NOT NULL COMMENT '发布人id',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_category` (`category_id`),
  KEY `idx_seller` (`seller_id`),
  KEY `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- ---------- 订单表 ----------
CREATE TABLE IF NOT EXISTS `orders` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `order_no` varchar(32) NOT NULL COMMENT '订单号',
  `buyer_id` int NOT NULL COMMENT '买家id',
  `seller_id` int NOT NULL COMMENT '卖家id',
  `goods_id` bigint NOT NULL COMMENT '商品id',
  `price` decimal(10,2) NOT NULL COMMENT '成交价',
  `status` tinyint NOT NULL DEFAULT '1' COMMENT '1待确认 2已完成 3已取消',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_order_no` (`order_no`),
  KEY `idx_buyer` (`buyer_id`),
  KEY `idx_seller` (`seller_id`),
  KEY `idx_goods` (`goods_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- ---------- 收藏表 ----------
CREATE TABLE IF NOT EXISTS `favorites` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` int NOT NULL COMMENT '收藏人',
  `goods_id` bigint NOT NULL COMMENT '商品id',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_goods` (`user_id`,`goods_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- ---------- 收货地址表 ----------
CREATE TABLE IF NOT EXISTS `address` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` int NOT NULL,
  `receiver` varchar(50) NOT NULL COMMENT '联系人',
  `phone` varchar(20) NOT NULL COMMENT '联系电话',
  `address` varchar(200) NOT NULL COMMENT '地址/面交地点',
  `is_default` tinyint NOT NULL DEFAULT '0',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- ---------- 校园面交点字典表（GEO 附近闲置：发布时选点，后端取经纬度） ----------
CREATE TABLE IF NOT EXISTS `pickup_spot` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `name` varchar(50) NOT NULL COMMENT '面交点名称（唯一）',
  `longitude` decimal(10,7) NOT NULL COMMENT '经度',
  `latitude` decimal(10,7) NOT NULL COMMENT '纬度',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_spot_name` (`name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='校园面交点字典';

-- ---------- 积分流水表 ----------
CREATE TABLE IF NOT EXISTS `point_log` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` int NOT NULL COMMENT '用户id',
  `delta` int NOT NULL COMMENT '积分变化（正加负扣）',
  `reason` varchar(32) NOT NULL COMMENT 'sign / sign_streak / order_done / order_cancel / review_good / review_bad',
  `ref_id` bigint DEFAULT NULL COMMENT '关联业务id（订单id / 评价id，签到为null）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_point_user` (`user_id`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='积分流水';

-- ---------- 买卖互评表 ----------
CREATE TABLE IF NOT EXISTS `review` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `order_id` bigint NOT NULL COMMENT '订单id',
  `goods_id` bigint NOT NULL COMMENT '商品id（冗余，方便按商品查评价）',
  `reviewer_id` int NOT NULL COMMENT '评价人id',
  `reviewee_id` int NOT NULL COMMENT '被评价人id',
  `role` tinyint NOT NULL COMMENT '1买家评卖家 2卖家评买家',
  `rating` tinyint NOT NULL COMMENT '1-5星',
  `content` varchar(500) DEFAULT '' COMMENT '评价内容',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_order_reviewer` (`order_id`,`reviewer_id`),
  KEY `idx_review_goods` (`goods_id`),
  KEY `idx_review_reviewee` (`reviewee_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='买卖互评';

-- ---------- 初始化类目（幂等：重复执行脚本不会插入重复类目）----------
INSERT INTO category (category_name, category_alias, create_user)
SELECT '教材教辅', 'jc', 1 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM category WHERE category_alias = 'jc');
INSERT INTO category (category_name, category_alias, create_user)
SELECT '电子设备', 'dz', 1 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM category WHERE category_alias = 'dz');
INSERT INTO category (category_name, category_alias, create_user)
SELECT '服饰鞋包', 'fs', 1 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM category WHERE category_alias = 'fs');
INSERT INTO category (category_name, category_alias, create_user)
SELECT '生活用品', 'sh', 1 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM category WHERE category_alias = 'sh');
INSERT INTO category (category_name, category_alias, create_user)
SELECT '运动户外', 'yd', 1 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM category WHERE category_alias = 'yd');

-- ---------- 初始化面交点字典（幂等；坐标为演示用基准点，按校园相对位置摆放，不指向真实门牌） ----------
INSERT INTO pickup_spot (name, longitude, latitude)
SELECT '图书馆南门', 110.0040000, 27.5680000 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM pickup_spot WHERE name = '图书馆南门');
INSERT INTO pickup_spot (name, longitude, latitude)
SELECT '第一食堂门口', 110.0046000, 27.5686000 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM pickup_spot WHERE name = '第一食堂门口');
INSERT INTO pickup_spot (name, longitude, latitude)
SELECT '东区宿舍3栋', 110.0052000, 27.5676000 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM pickup_spot WHERE name = '东区宿舍3栋');
INSERT INTO pickup_spot (name, longitude, latitude)
SELECT '体育馆正门', 110.0028000, 27.5694000 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM pickup_spot WHERE name = '体育馆正门');
INSERT INTO pickup_spot (name, longitude, latitude)
SELECT '教学楼A栋大厅', 110.0033000, 27.5690000 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM pickup_spot WHERE name = '教学楼A栋大厅');
INSERT INTO pickup_spot (name, longitude, latitude)
SELECT '西门快递驿站', 110.0014000, 27.5668000 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM pickup_spot WHERE name = '西门快递驿站');
INSERT INTO pickup_spot (name, longitude, latitude)
SELECT '大学生活动中心', 110.0059000, 27.5696000 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM pickup_spot WHERE name = '大学生活动中心');
INSERT INTO pickup_spot (name, longitude, latitude)
SELECT '操场看台', 110.0029000, 27.5670000 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM pickup_spot WHERE name = '操场看台');
INSERT INTO pickup_spot (name, longitude, latitude)
SELECT '北区宿舍6栋', 110.0043000, 27.5704000 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM pickup_spot WHERE name = '北区宿舍6栋');
INSERT INTO pickup_spot (name, longitude, latitude)
SELECT '校医院门口', 110.0063000, 27.5664000 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM pickup_spot WHERE name = '校医院门口');
