-- ============================================================
-- trade 演示数据（v2，可重复执行）
-- 作用：清掉历史测试残留（旧测试留下的 74 条“测试商品-可见性”之类），
--       给除 user 之外的表各插入一批能互相串起来的数据：
--       类目 5、商品 15、订单 5、评价 6、收藏 7、地址 5、积分流水（签到 + 订单 + 评价）
-- 说明：
--   1. 不新增 user 行，只用现有 4 个账号：18 testuser1（空账号）、19 user1、20 user2、21 user3
--   2. 对 user 表只做两件事：把 19/20/21 的注册时间改到 2026-08-28（让后面的签到/订单时间不早于注册），
--      以及最后按积分流水汇总回填 points
--   3. pickup_spot 是字典表，由 schema.sql / migration-v2.sql 初始化，这里不动
--   4. 商品经纬度由 pickup_spot 回填；Redis GEO 由应用启动时 GeoWarmupRunner 自动预热
-- ============================================================

USE `trade`;
SET NAMES utf8mb4;

TRUNCATE TABLE `review`;
TRUNCATE TABLE `point_log`;
TRUNCATE TABLE `favorites`;
TRUNCATE TABLE `address`;
TRUNCATE TABLE `orders`;
TRUNCATE TABLE `goods`;
ALTER TABLE `goods` AUTO_INCREMENT = 1001;
TRUNCATE TABLE `category`;

-- ---------- 用户注册时间（仅对 19/20/21 三个演示账号） ----------
UPDATE `user` SET create_time = '2026-08-28 09:00:00', update_time = '2026-08-28 09:00:00'
WHERE id IN (19, 20, 21);

-- ---------- 类目 ----------
INSERT INTO category (category_name, category_alias, create_user, create_time, update_time) VALUES
('教材教辅', 'jc', 19, '2026-08-29 10:00:00', '2026-08-29 10:00:00'),
('电子设备', 'dz', 19, '2026-08-29 10:00:00', '2026-08-29 10:00:00'),
('服饰鞋包', 'fs', 19, '2026-08-29 10:00:00', '2026-08-29 10:00:00'),
('生活用品', 'sh', 19, '2026-08-29 10:00:00', '2026-08-29 10:00:00'),
('运动户外', 'yd', 19, '2026-08-29 10:00:00', '2026-08-29 10:00:00');

SET @c_jc = (SELECT id FROM category WHERE category_alias = 'jc');
SET @c_dz = (SELECT id FROM category WHERE category_alias = 'dz');
SET @c_fs = (SELECT id FROM category WHERE category_alias = 'fs');
SET @c_sh = (SELECT id FROM category WHERE category_alias = 'sh');
SET @c_yd = (SELECT id FROM category WHERE category_alias = 'yd');

-- ---------- 商品（15 件：在售 9、已售出 4[含1件待确认占用]、已下架 1、待审核 1） ----------
INSERT INTO goods (title, description, price, original_price, pickup_spot, category_id, seller_id, status, view_count, create_user, create_time, update_time)
VALUES ('高等数学同济第七版上下册', '大一用过的教材，笔记不多，两本一起出', 25.00, 89.00, '图书馆南门', @c_jc, 19, 1, 86, 19, '2026-10-02 10:20:00', '2026-10-02 10:20:00');
SET @g1 = LAST_INSERT_ID();

INSERT INTO goods (title, description, price, original_price, pickup_spot, category_id, seller_id, status, view_count, create_user, create_time, update_time)
VALUES ('王道考研 408 数据结构复习指导', '只翻了前两章，基本全新', 30.00, 59.80, '第一食堂门口', @c_jc, 20, 1, 45, 20, '2026-10-05 15:00:00', '2026-10-05 15:00:00');
SET @g2 = LAST_INSERT_ID();

INSERT INTO goods (title, description, price, original_price, pickup_spot, category_id, seller_id, status, view_count, create_user, create_time, update_time)
VALUES ('大学英语四级真题及题型全解', '附赠词汇小册子，有少量铅笔标记已擦掉', 12.00, 35.00, '教学楼A栋大厅', @c_jc, 21, 1, 33, 21, '2026-10-18 09:00:00', '2026-10-18 09:00:00');
SET @g3 = LAST_INSERT_ID();

INSERT INTO goods (title, description, price, original_price, pickup_spot, category_id, seller_id, status, view_count, create_user, create_time, update_time)
VALUES ('罗技 M720 无线鼠标', '支持三设备切换，用了半年，滚轮正常', 79.00, 199.00, '图书馆南门', @c_dz, 19, 2, 64, 19, '2026-10-20 11:00:00', '2026-12-15 11:05:00');
SET @g4 = LAST_INSERT_ID();

INSERT INTO goods (title, description, price, original_price, pickup_spot, category_id, seller_id, status, view_count, create_user, create_time, update_time)
VALUES ('iPad 第9代 64G 深空灰', '带原装充电头，电池健康 91%，屏幕无划痕', 1350.00, 2499.00, '东区宿舍3栋', @c_dz, 20, 1, 158, 20, '2026-11-10 10:00:00', '2026-11-10 10:00:00');
SET @g5 = LAST_INSERT_ID();

INSERT INTO goods (title, description, price, original_price, pickup_spot, category_id, seller_id, status, view_count, create_user, create_time, update_time)
VALUES ('小米蓝牙耳机 Air2 SE', '用了三个月，左右声道正常，附充电线', 45.00, 129.00, '西门快递驿站', @c_dz, 21, 2, 72, 21, '2026-10-10 10:00:00', '2026-10-12 12:30:00');
SET @g6 = LAST_INSERT_ID();

INSERT INTO goods (title, description, price, original_price, pickup_spot, category_id, seller_id, status, view_count, create_user, create_time, update_time)
VALUES ('耐克运动外套 L 码', '只穿过几次，拉链和口袋都完好', 120.00, 399.00, '体育馆正门', @c_fs, 19, 1, 21, 19, '2026-10-22 16:00:00', '2026-10-22 16:00:00');
SET @g7 = LAST_INSERT_ID();

INSERT INTO goods (title, description, price, original_price, pickup_spot, category_id, seller_id, status, view_count, create_user, create_time, update_time)
VALUES ('帆布双肩包', '可装 15 寸电脑，闲置出售', 35.00, 79.00, '东区宿舍3栋', @c_fs, 20, 1, 15, 20, '2026-12-01 10:00:00', '2026-12-08 10:00:00');
SET @g8 = LAST_INSERT_ID();

INSERT INTO goods (title, description, price, original_price, pickup_spot, category_id, seller_id, status, view_count, create_user, create_time, update_time)
VALUES ('宿舍小台灯（护眼可调光）', '三档调光，夹式，USB 供电', 18.00, 39.00, '北区宿舍6栋', @c_sh, 21, 1, 40, 21, '2026-11-01 10:00:00', '2026-11-01 10:00:00');
SET @g9 = LAST_INSERT_ID();

INSERT INTO goods (title, description, price, original_price, pickup_spot, category_id, seller_id, status, view_count, create_user, create_time, update_time)
VALUES ('电热水壶 1.5L', '不锈钢内胆，煮水自动断电', 25.00, 79.00, '第一食堂门口', @c_sh, 19, 2, 52, 19, '2026-10-30 10:00:00', '2026-11-03 16:20:00');
SET @g10 = LAST_INSERT_ID();

INSERT INTO goods (title, description, price, original_price, pickup_spot, category_id, seller_id, status, view_count, create_user, create_time, update_time)
VALUES ('哑铃一对 5kg', '包胶款，不伤地板', 50.00, 99.00, '操场看台', @c_yd, 20, 1, 27, 20, '2026-11-20 10:00:00', '2026-11-20 10:00:00');
SET @g11 = LAST_INSERT_ID();

INSERT INTO goods (title, description, price, original_price, pickup_spot, category_id, seller_id, status, view_count, create_user, create_time, update_time)
VALUES ('捷安特二手公路车', '刚挂上来还没审核', 380.00, 1280.00, '大学生活动中心', @c_yd, 21, 4, 3, 21, '2026-12-21 10:00:00', '2026-12-21 10:00:00');
SET @g12 = LAST_INSERT_ID();

INSERT INTO goods (title, description, price, original_price, pickup_spot, category_id, seller_id, status, view_count, create_user, create_time, update_time)
VALUES ('考研英语长难句解析', '买重复了，已下架', 15.00, 42.00, '大学生活动中心', @c_jc, 20, 3, 28, 20, '2026-10-28 10:00:00', '2026-12-02 10:00:00');
SET @g13 = LAST_INSERT_ID();

INSERT INTO goods (title, description, price, original_price, pickup_spot, category_id, seller_id, status, view_count, create_user, create_time, update_time)
VALUES ('保温杯 500ml 全新', '316 不锈钢，没用过，包装还在', 28.00, 59.00, '校医院门口', @c_sh, 19, 1, 11, 19, '2026-12-10 10:00:00', '2026-12-10 10:00:00');
SET @g14 = LAST_INSERT_ID();

INSERT INTO goods (title, description, price, original_price, pickup_spot, category_id, seller_id, status, view_count, create_user, create_time, update_time)
VALUES ('羽毛球拍双拍套装', '含 3 个球，网线完好', 60.00, 150.00, '体育馆正门', @c_yd, 20, 2, 48, 20, '2026-11-16 10:00:00', '2026-11-18 18:10:00');
SET @g15 = LAST_INSERT_ID();

-- 面交点名称 → 经纬度（从字典回填）
UPDATE goods g JOIN pickup_spot s ON s.name = g.pickup_spot
SET g.longitude = s.longitude, g.latitude = s.latitude;

-- ---------- 订单 ----------
-- O1 已完成：买家 19 买卖家 21 的耳机 @g6
INSERT INTO orders (order_no, buyer_id, seller_id, goods_id, price, status, create_time, update_time)
VALUES ('20261012090000a1b2c3d4', 19, 21, @g6, 45.00, 2, '2026-10-12 09:00:00', '2026-10-12 12:30:00');
SET @o1 = LAST_INSERT_ID();

-- O2 已完成：买家 20 买卖家 19 的水壶 @g10
INSERT INTO orders (order_no, buyer_id, seller_id, goods_id, price, status, create_time, update_time)
VALUES ('20261103100000e5f6a7b8', 20, 19, @g10, 25.00, 2, '2026-11-03 10:00:00', '2026-11-03 16:20:00');
SET @o2 = LAST_INSERT_ID();

-- O3 已完成：买家 21 买卖家 20 的羽毛球拍 @g15
INSERT INTO orders (order_no, buyer_id, seller_id, goods_id, price, status, create_time, update_time)
VALUES ('20261118140000c9d0e1f2', 21, 20, @g15, 60.00, 2, '2026-11-18 14:00:00', '2026-11-18 18:10:00');
SET @o3 = LAST_INSERT_ID();

-- O4 待确认：买家 21 下单卖家 19 的鼠标 @g4（商品已被占，状态 2）
INSERT INTO orders (order_no, buyer_id, seller_id, goods_id, price, status, create_time, update_time)
VALUES ('202612151100002468ace0', 21, 19, @g4, 79.00, 1, '2026-12-15 11:00:00', '2026-12-15 11:00:00');
SET @o4 = LAST_INSERT_ID();

-- O5 已取消：买家 19 下单卖家 20 的双肩包 @g8，取消后商品回到在售
INSERT INTO orders (order_no, buyer_id, seller_id, goods_id, price, status, create_time, update_time)
VALUES ('202612080930001357bdf0', 19, 20, @g8, 35.00, 3, '2026-12-08 09:30:00', '2026-12-08 10:00:00');
SET @o5 = LAST_INSERT_ID();

-- ---------- 积分流水 ----------
-- 签到流水：19 号从 2026-09-24 起连续 89 天；20 号从 2026-11-07 起连续 45 天；21 号从 2026-12-02 起连续 20 天
INSERT INTO point_log (user_id, delta, reason, ref_id, create_time)
WITH RECURSIVE seq(n) AS (SELECT 0 UNION ALL SELECT n + 1 FROM seq WHERE n < 88)
SELECT 19, 1, 'sign', NULL, DATE_ADD('2026-09-24 08:00:00', INTERVAL n DAY) FROM seq;

INSERT INTO point_log (user_id, delta, reason, ref_id, create_time)
WITH RECURSIVE seq(n) AS (SELECT 0 UNION ALL SELECT n + 1 FROM seq WHERE n < 88)
SELECT 19, 5, 'sign_streak', NULL, DATE_ADD('2026-09-24 08:00:00', INTERVAL n DAY)
FROM seq WHERE (n + 1) % 7 = 0;

INSERT INTO point_log (user_id, delta, reason, ref_id, create_time)
WITH RECURSIVE seq(n) AS (SELECT 0 UNION ALL SELECT n + 1 FROM seq WHERE n < 44)
SELECT 20, 1, 'sign', NULL, DATE_ADD('2026-11-07 08:00:00', INTERVAL n DAY) FROM seq;

INSERT INTO point_log (user_id, delta, reason, ref_id, create_time)
WITH RECURSIVE seq(n) AS (SELECT 0 UNION ALL SELECT n + 1 FROM seq WHERE n < 44)
SELECT 20, 5, 'sign_streak', NULL, DATE_ADD('2026-11-07 08:00:00', INTERVAL n DAY)
FROM seq WHERE (n + 1) % 7 = 0;

INSERT INTO point_log (user_id, delta, reason, ref_id, create_time)
WITH RECURSIVE seq(n) AS (SELECT 0 UNION ALL SELECT n + 1 FROM seq WHERE n < 19)
SELECT 21, 1, 'sign', NULL, DATE_ADD('2026-12-02 08:00:00', INTERVAL n DAY) FROM seq;

INSERT INTO point_log (user_id, delta, reason, ref_id, create_time)
WITH RECURSIVE seq(n) AS (SELECT 0 UNION ALL SELECT n + 1 FROM seq WHERE n < 19)
SELECT 21, 5, 'sign_streak', NULL, DATE_ADD('2026-12-02 08:00:00', INTERVAL n DAY)
FROM seq WHERE (n + 1) % 7 = 0;

-- 订单完成：买卖双方各 +10
INSERT INTO point_log (user_id, delta, reason, ref_id, create_time) VALUES
(19, 10, 'order_done', @o1, '2026-10-12 12:30:00'),
(21, 10, 'order_done', @o1, '2026-10-12 12:30:00'),
(20, 10, 'order_done', @o2, '2026-11-03 16:20:00'),
(19, 10, 'order_done', @o2, '2026-11-03 16:20:00'),
(21, 10, 'order_done', @o3, '2026-11-18 18:10:00'),
(20, 10, 'order_done', @o3, '2026-11-18 18:10:00');

-- 订单取消：取消方 19 号 -2
INSERT INTO point_log (user_id, delta, reason, ref_id, create_time)
VALUES (19, -2, 'order_cancel', @o5, '2026-12-08 10:00:00');

-- ---------- 评价（只评已完成订单 O1-O3，每单买卖双方各一条） ----------
-- O1：19(买家) 评 21(卖家) 5 星；21(卖家) 评 19(买家) 5 星
INSERT INTO review (order_id, goods_id, reviewer_id, reviewee_id, role, rating, content, create_time)
VALUES (@o1, @g6, 19, 21, 1, 5, '耳机成色和描述一致，交易很顺利', '2026-10-12 13:05:00');
SET @r1 = LAST_INSERT_ID();
INSERT INTO review (order_id, goods_id, reviewer_id, reviewee_id, role, rating, content, create_time)
VALUES (@o1, @g6, 21, 19, 2, 5, '爽快，到了就确认收货', '2026-10-12 13:10:00');
SET @r2 = LAST_INSERT_ID();

-- O2：20(买家) 评 19(卖家) 4 星；19(卖家) 评 20(买家) 5 星
INSERT INTO review (order_id, goods_id, reviewer_id, reviewee_id, role, rating, content, create_time)
VALUES (@o2, @g10, 20, 19, 1, 4, '烧水很快，壶底有一点水垢，不影响使用', '2026-11-03 17:00:00');
SET @r3 = LAST_INSERT_ID();
INSERT INTO review (order_id, goods_id, reviewer_id, reviewee_id, role, rating, content, create_time)
VALUES (@o2, @g10, 19, 20, 2, 5, '很准时，到了就确认收货', '2026-11-03 17:05:00');
SET @r4 = LAST_INSERT_ID();

-- O3：21(买家) 评 20(卖家) 2 星；20(卖家) 评 21(买家) 3 星
INSERT INTO review (order_id, goods_id, reviewer_id, reviewee_id, role, rating, content, create_time)
VALUES (@o3, @g15, 21, 20, 1, 2, '握把胶有点脱落，和描述不太符', '2026-11-18 19:00:00');
SET @r5 = LAST_INSERT_ID();
INSERT INTO review (order_id, goods_id, reviewer_id, reviewee_id, role, rating, content, create_time)
VALUES (@o3, @g15, 20, 21, 2, 3, '沟通正常，确认稍慢', '2026-11-18 19:20:00');
SET @r6 = LAST_INSERT_ID();

-- 评价积分：r1 5星→21 +5；r2 5星→19 +5；r3 4星→19 +5；r4 5星→20 +5；r5 2星→20 -3；r6 3星不计分
INSERT INTO point_log (user_id, delta, reason, ref_id, create_time) VALUES
(21, 5, 'review_good', @r1, '2026-10-12 13:05:00'),
(19, 5, 'review_good', @r2, '2026-10-12 13:10:00'),
(19, 5, 'review_good', @r3, '2026-11-03 17:00:00'),
(20, 5, 'review_good', @r4, '2026-11-03 17:05:00'),
(20, -3, 'review_bad', @r5, '2026-11-18 19:00:00');

-- ---------- 收藏 ----------
INSERT INTO favorites (user_id, goods_id, create_time) VALUES
(19, @g5, '2026-11-11 09:00:00'),
(19, @g9, '2026-11-02 09:00:00'),
(19, @g14, '2026-12-11 09:00:00'),
(20, @g1, '2026-10-03 09:00:00'),
(20, @g7, '2026-10-23 09:00:00'),
(21, @g2, '2026-10-06 09:00:00'),
(21, @g11, '2026-11-21 09:00:00');

-- ---------- 收货地址 ----------
INSERT INTO address (user_id, receiver, phone, address, is_default, create_time, update_time) VALUES
(19, '陈同学', '13800001001', '图书馆南门面交', 1, '2026-08-28 10:00:00', '2026-08-28 10:00:00'),
(19, '陈同学', '13800001001', '东区宿舍3栋楼下', 0, '2026-08-28 10:05:00', '2026-08-28 10:05:00'),
(20, '李同学', '13800001002', '第一食堂门口', 1, '2026-08-28 10:10:00', '2026-08-28 10:10:00'),
(21, '王同学', '13800001003', '北区宿舍6栋楼下', 1, '2026-08-28 10:15:00', '2026-08-28 10:15:00'),
(21, '王同学', '13800001003', '操场看台', 0, '2026-08-28 10:20:00', '2026-08-28 10:20:00');

-- ---------- 按流水汇总积分（对账：把下面两条 SELECT 的结果与预期对比） ----------
UPDATE `user` u
SET u.points = (SELECT COALESCE(SUM(p.delta), 0) FROM point_log p WHERE p.user_id = u.id);

-- 校验：各用户积分与等级
SELECT u.id, u.username, u.points,
       CASE
         WHEN u.points >= 1500 THEN 'Lv5 校园名人'
         WHEN u.points >= 700  THEN 'Lv4 达人'
         WHEN u.points >= 300  THEN 'Lv3 熟手'
         WHEN u.points >= 100  THEN 'Lv2 常客'
         ELSE 'Lv1 新芽'
       END AS level_name
FROM `user` u ORDER BY u.id;

-- 校验：各表行数（期望：category 5 / goods 15 / orders 5 / review 6 / favorites 7 / address 5 / point_log 186）
SELECT 'category' t, COUNT(*) c FROM category
UNION ALL SELECT 'goods', COUNT(*) FROM goods
UNION ALL SELECT 'orders', COUNT(*) FROM orders
UNION ALL SELECT 'review', COUNT(*) FROM review
UNION ALL SELECT 'favorites', COUNT(*) FROM favorites
UNION ALL SELECT 'address', COUNT(*) FROM address
UNION ALL SELECT 'point_log', COUNT(*) FROM point_log
UNION ALL SELECT 'pickup_spot', COUNT(*) FROM pickup_spot;
