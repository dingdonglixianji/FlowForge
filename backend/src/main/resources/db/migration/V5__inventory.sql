INSERT INTO permissions VALUES ('sales.write'),('sales.all'),('inventory.read'),('inventory.post');
INSERT INTO role_permissions(tenant_id,role_id,permission)
SELECT r.tenant_id,r.id,p.code FROM roles r CROSS JOIN permissions p WHERE
 (r.code='ADMIN' AND p.code IN ('sales.write','sales.all','inventory.read')) OR
 (r.code='AUDIT' AND p.code IN ('sales.all','inventory.read')) OR
 (r.code='SELL' AND p.code='sales.write') OR
 (r.code='STORE' AND p.code IN ('inventory.read','inventory.post'));

CREATE TABLE sales_orders (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, tenant_id BIGINT NOT NULL,
 order_no VARCHAR(40) NOT NULL, customer_id BIGINT NOT NULL, warehouse_id BIGINT NOT NULL,
 customer_name VARCHAR(100) NOT NULL, warehouse_name VARCHAR(100) NOT NULL,
 amount DECIMAL(18,2) NOT NULL CHECK(amount>=0), status VARCHAR(24) NOT NULL DEFAULT 'DRAFT',
 note VARCHAR(300) NOT NULL, INDEX(tenant_id,status,created_at), INDEX(tenant_id,created_by,id),
 FOREIGN KEY(tenant_id,customer_id) REFERENCES partners(tenant_id,id),
 FOREIGN KEY(tenant_id,warehouse_id) REFERENCES warehouses(tenant_id,id),
 version INT NOT NULL DEFAULT 0,
 created_by BIGINT NOT NULL, updated_by BIGINT NOT NULL,
 created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
 updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 UNIQUE(tenant_id,id), UNIQUE(tenant_id,order_no),
 FOREIGN KEY(tenant_id,created_by) REFERENCES memberships(tenant_id,id),
 FOREIGN KEY(tenant_id,updated_by) REFERENCES memberships(tenant_id,id)
);

CREATE TABLE sales_items (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, tenant_id BIGINT NOT NULL,
 order_id BIGINT NOT NULL, product_id BIGINT NOT NULL,
 sku VARCHAR(48) NOT NULL, name VARCHAR(100) NOT NULL, unit VARCHAR(12) NOT NULL,
 qty INT NOT NULL CHECK(qty>0), unit_price DECIMAL(18,2) NOT NULL CHECK(unit_price>=0),
 subtotal DECIMAL(18,2) NOT NULL, UNIQUE(tenant_id,id), UNIQUE(tenant_id,order_id,product_id),
 FOREIGN KEY(tenant_id,order_id) REFERENCES sales_orders(tenant_id,id),
 FOREIGN KEY(tenant_id,product_id) REFERENCES products(tenant_id,id)
);


ALTER TABLE purchase_orders ADD COLUMN cancel_reason VARCHAR(300);
ALTER TABLE sales_orders ADD COLUMN cancel_reason VARCHAR(300);

CREATE TABLE stock_balances (
 tenant_id BIGINT NOT NULL,warehouse_id BIGINT NOT NULL,product_id BIGINT NOT NULL,
 qty BIGINT NOT NULL CHECK(qty>=0),updated_at TIMESTAMP(6) DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
 PRIMARY KEY(tenant_id,warehouse_id,product_id),
 FOREIGN KEY(tenant_id,warehouse_id) REFERENCES warehouses(tenant_id,id),
 FOREIGN KEY(tenant_id,product_id) REFERENCES products(tenant_id,id)
);
CREATE TABLE stock_movements (
 id BIGINT PRIMARY KEY AUTO_INCREMENT,tenant_id BIGINT NOT NULL,
 warehouse_id BIGINT NOT NULL,product_id BIGINT NOT NULL,
 delta BIGINT NOT NULL,balance_after BIGINT NOT NULL CHECK(balance_after>=0),
 purchase_item_id BIGINT,sales_item_id BIGINT,actor BIGINT NOT NULL,
 created_at TIMESTAMP(6) DEFAULT CURRENT_TIMESTAMP(6),
 CHECK((delta>0 AND purchase_item_id IS NOT NULL AND sales_item_id IS NULL)
    OR (delta<0 AND sales_item_id IS NOT NULL AND purchase_item_id IS NULL)),
 UNIQUE(tenant_id,purchase_item_id), UNIQUE(tenant_id,sales_item_id),
 INDEX(tenant_id,warehouse_id,product_id,created_at),INDEX(tenant_id,id),
 FOREIGN KEY(tenant_id,warehouse_id,product_id) REFERENCES stock_balances(tenant_id,warehouse_id,product_id),
 FOREIGN KEY(tenant_id,purchase_item_id) REFERENCES purchase_items(tenant_id,id),
 FOREIGN KEY(tenant_id,sales_item_id) REFERENCES sales_items(tenant_id,id),
 FOREIGN KEY(tenant_id,actor) REFERENCES memberships(tenant_id,id)
);
CREATE TABLE idempotency_records (
 tenant_id BIGINT NOT NULL, actor BIGINT NOT NULL, operation VARCHAR(40) NOT NULL,
 request_key VARBINARY(128) NOT NULL, request_hash CHAR(64) NOT NULL, result MEDIUMTEXT,
 created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(tenant_id,actor,operation,request_key),
 FOREIGN KEY(tenant_id,actor) REFERENCES memberships(tenant_id,id)
);
