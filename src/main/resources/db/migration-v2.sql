-- ============================================================
-- 已有 trade 库升级到 v2（只执行一次；新库直接用 schema.sql）
-- 内容：user.points、goods 面交点三列、pickup_spot / point_log / review 三张表、面交点字典
-- ============================================================

USE `trade`;

ALTER TABLE `user`
  ADD COLUMN `points` int NOT NULL DEFAULT 0 COMMENT '积分（等级由积分实时换算，不单独存列）' AFTER `user_pic`;

ALTER TABLE `goods`
  ADD COLUMN `pickup_spot` varchar(50) DEFAULT NULL COMMENT '面交点名称（对应 pickup_spot.name）' AFTER `cover_img`,
  ADD COLUMN `longitude` decimal(10,7) DEFAULT NULL COMMENT '面交点经度' AFTER `pickup_spot`,
  ADD COLUMN `latitude` decimal(10,7) DEFAULT NULL COMMENT '面交点纬度' AFTER `longitude`;

CREATE TABLE IF NOT EXISTS `pickup_spot` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `name` varchar(50) NOT NULL COMMENT '面交点名称（唯一）',
  `longitude` decimal(10,7) NOT NULL COMMENT '经度',
  `latitude` decimal(10,7) NOT NULL COMMENT '纬度',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_spot_name` (`name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='校园面交点字典';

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
