-- Copyright 2026 agwlvssainokuni
--
-- Licensed under the Apache License, Version 2.0 (the "License");
-- you may not use this file except in compliance with the License.
-- You may obtain a copy of the License at
--
--     http://www.apache.org/licenses/LICENSE-2.0
--
-- Unless required by applicable law or agreed to in writing, software
-- distributed under the License is distributed on an "AS IS" BASIS,
-- WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
-- See the License for the specific language governing permissions and
-- limitations under the License.

-- 対象DB の見本（MySQL と MariaDB で共通）。compose.yaml の profile「targets」で流す
SET NAMES utf8mb4;
SET time_zone = '+00:00';
ALTER DATABASE sales CHARACTER SET utf8mb4;

-- 読み取りの利用者（MS_TARGET_USERNAME）と、書き込みの利用者（MS_TARGET_WRITE_USERNAME）を分ける
CREATE USER 'reader'@'%' IDENTIFIED BY 'reader';
CREATE USER 'writer'@'%' IDENTIFIED BY 'writer';
GRANT SELECT, SHOW VIEW ON sales.* TO 'reader'@'%';
GRANT SELECT, INSERT, UPDATE, DELETE ON sales.* TO 'writer'@'%';

CREATE TABLE numbers (n BIGINT NOT NULL PRIMARY KEY);
INSERT INTO numbers
WITH d AS (SELECT 0 AS v UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4
    UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9)
SELECT a.v + b.v * 10 + c.v * 100 + e.v * 1000 + f.v * 10000 + 1
FROM d a, d b, d c, d e, d f WHERE f.v < 3;

CREATE TABLE sales.customers (
    code VARCHAR(10) NOT NULL COMMENT '顧客コード',
    name VARCHAR(100) NOT NULL COMMENT '名前',
    city VARCHAR(50) COMMENT '市区町村',
    phone VARCHAR(20) COMMENT '電話番号',
    memo TEXT COMMENT 'メモ',
    active BOOLEAN DEFAULT TRUE NOT NULL COMMENT '取引中',
    PRIMARY KEY (code),
    CONSTRAINT uq_customers_name UNIQUE (name, city)
) COMMENT = '顧客';
CREATE TABLE sales.products (
    id BIGINT AUTO_INCREMENT COMMENT '商品番号',
    name VARCHAR(100) NOT NULL COMMENT '商品名',
    category VARCHAR(20) DEFAULT 'GOODS' NOT NULL COMMENT '分類',
    price DECIMAL(12, 2) NOT NULL COMMENT '単価',
    released_on DATE COMMENT '発売日',
    PRIMARY KEY (id)
) COMMENT = '商品';
CREATE TABLE sales.orders (
    id BIGINT AUTO_INCREMENT COMMENT '注文番号',
    status VARCHAR(20) DEFAULT 'NEW' NOT NULL COMMENT '状態',
    customer_code VARCHAR(10) NOT NULL COMMENT '顧客コード',
    amount DECIMAL(12, 2) NOT NULL COMMENT '金額',
    ordered_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '受注日時',
    `order` INT COMMENT '並び順',
    note VARCHAR(200) COMMENT '備考',
    PRIMARY KEY (id),
    CONSTRAINT fk_orders_customer FOREIGN KEY (customer_code) REFERENCES sales.customers (code)
) COMMENT = '注文';
CREATE TABLE sales.order_items (
    order_id BIGINT NOT NULL COMMENT '注文番号',
    line_no INT NOT NULL COMMENT '明細番号',
    product_id BIGINT NOT NULL COMMENT '商品番号',
    quantity INT NOT NULL COMMENT '数量',
    PRIMARY KEY (order_id, line_no),
    CONSTRAINT fk_items_order FOREIGN KEY (order_id) REFERENCES sales.orders (id),
    CONSTRAINT fk_items_product FOREIGN KEY (product_id) REFERENCES sales.products (id)
) COMMENT = '注文明細';
CREATE TABLE sales.`商品分類` (
    `分類コード` VARCHAR(20) NOT NULL,
    `分類名` VARCHAR(50) NOT NULL,
    PRIMARY KEY (`分類コード`)
) COMMENT = '商品分類';
CREATE TABLE sales.import_log (
    logged_at DATETIME(6),
    message VARCHAR(200)
) COMMENT = '取込の記録';
CREATE TABLE sales.access_log (
    id BIGINT NOT NULL COMMENT '番号',
    accessed_at DATETIME(6) NOT NULL COMMENT '日時',
    path VARCHAR(200) NOT NULL COMMENT 'ページ',
    duration_ms INT NOT NULL COMMENT '所要時間（ミリ秒）',
    PRIMARY KEY (id)
) COMMENT = 'アクセスの記録';
CREATE TABLE sales.all_types (
    id INT NOT NULL,
    c_bigint BIGINT,
    c_decimal DECIMAL(20, 5),
    c_double DOUBLE PRECISION,
    c_boolean BOOLEAN,
    c_char CHAR(5),
    c_text TEXT,
    c_date DATE,
    c_time TIME,
    c_datetime DATETIME(6),
    c_instant TIMESTAMP(6) NULL,
    c_uuid CHAR(36),
    c_binary VARBINARY(100),
    c_json JSON,
    PRIMARY KEY (id)
) COMMENT = '型の見本';
CREATE VIEW sales.order_summary AS
SELECT o.id, c.name AS customer_name, o.status, o.amount
FROM sales.orders o JOIN sales.customers c ON c.code = o.customer_code;

INSERT INTO sales.customers (code, name, city, phone, memo) VALUES
    ('C001', '山田商店', '千代田区', '03-0000-0001', '支払いは月末'),
    ('C002', '鈴木工業', '横浜市', '045-000-0002', NULL),
    ('C003', '佐藤電機', NULL, NULL, '');
INSERT INTO sales.customers (code, name, city)
SELECT CONCAT('X', LPAD(CAST(n AS CHAR), 4, '0')), CONCAT('見本の会社 ', CAST(n AS CHAR)), CASE MOD(n, 4) WHEN 0 THEN '大阪市' WHEN 1 THEN '名古屋市' WHEN 2 THEN '札幌市' ELSE NULL END
FROM numbers WHERE n <= 200;
INSERT INTO sales.products (name, category, price, released_on)
SELECT CONCAT('見本の商品 ', CAST(n AS CHAR)), CASE MOD(n, 3) WHEN 0 THEN 'SERVICE' ELSE 'GOODS' END, n * 120 + 0.5, DATE_ADD('2024-01-01', INTERVAL n DAY)
FROM numbers WHERE n <= 80;
INSERT INTO sales.orders (status, customer_code, amount, ordered_at, `order`, note)
SELECT CASE MOD(n, 5) WHEN 0 THEN 'CANCELLED' WHEN 1 THEN 'NEW' ELSE 'DONE' END,
    CASE MOD(n, 3) WHEN 0 THEN 'C001' WHEN 1 THEN 'C002' ELSE 'C003' END,
    MOD(n * 7919, 100000) + 0.25, DATE_SUB('2026-12-27 00:30:00', INTERVAL n * 37 MINUTE), CASE WHEN MOD(n, 4) = 0 THEN NULL ELSE n END,
    CASE MOD(n, 6) WHEN 0 THEN NULL WHEN 1 THEN '' WHEN 2 THEN '午前中の配達を希望' ELSE '特になし' END
FROM numbers WHERE n <= 1234;
INSERT INTO sales.order_items (order_id, line_no, product_id, quantity)
SELECT n, 1, MOD(n, 80) + 1, MOD(n, 9) + 1 FROM numbers WHERE n <= 1234;
INSERT INTO sales.order_items (order_id, line_no, product_id, quantity)
SELECT n, 2, MOD(n * 3, 80) + 1, 1 FROM numbers WHERE n <= 1234 AND MOD(n, 2) = 0;
INSERT INTO sales.`商品分類` VALUES ('GOODS', '物品'), ('SERVICE', 'サービス');
INSERT INTO sales.import_log VALUES ('2026-12-27 09:30:00.123456', '取込を始めた'), ('2026-12-27 09:30:00.123456', '取込が終わった');
INSERT INTO sales.access_log (id, accessed_at, path, duration_ms)
SELECT n, DATE_SUB('2026-12-27 09:30:00', INTERVAL n * 41 SECOND), CONCAT('/items/', CAST(MOD(n, 50) AS CHAR)), MOD(n * 31, 2000) FROM numbers;
INSERT INTO sales.all_types VALUES
    (1, 9223372036854775807, 123456789012345.12345, 1.5, TRUE, 'ab', '1行目
2行目', '2026-12-27', '09:30:00', '2026-12-27 09:30:00.123456', '2026-12-27 00:30:00.123456', '0b0c0d0e-0000-4000-8000-0000000000ff', X'0102', '{"a": 1}'),
    (2, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL),
    (3, -1, -0.00001, 1e-7, FALSE, '', '', '1900-01-01', '00:00:00', '2026-12-27 09:30:00.123456', '2026-12-27 00:30:00.123456', NULL, NULL, '[]');
DROP TABLE numbers;
