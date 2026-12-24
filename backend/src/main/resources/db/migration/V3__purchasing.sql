INSERT INTO permissions VALUES ('warehouse.read'),('warehouse.write'),('supplier.read'),('supplier.write'),('customer.read'),('customer.write'),('purchase.write'),('purchase.all');
INSERT INTO role_permissions(tenant_id,role_id,permission)
SELECT r.tenant_id,r.id,p.code FROM roles r CROSS JOIN permissions p WHERE
 (r.code='ADMIN' AND p.code IN ('warehouse.read','warehouse.write','supplier.read','supplier.write','customer.read','customer.write','purchase.write','purchase.all')) OR
 (r.code='STORE' AND p.code IN ('warehouse.read','warehouse.write')) OR
 (r.code='BUY' AND p.code IN ('warehouse.read','supplier.read','supplier.write','purchase.write')) OR
 (r.code='SELL' AND p.code IN ('warehouse.read','customer.read','customer.write')) OR
 (r.code='AUDIT' AND p.code IN ('warehouse.read','supplier.read','customer.read','purchase.all'));

CREATE TABLE warehouses (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, tenant_id BIGINT NOT NULL,
 code VARCHAR(48) NOT NULL, name VARCHAR(100) NOT NULL, address VARCHAR(200) NOT NULL,
 contact VARCHAR(48) NOT NULL, phone VARCHAR(32) NOT NULL, active BOOLEAN NOT NULL,
 INDEX(tenant_id,active,created_at),
 version INT NOT NULL DEFAULT 0,
 created_by BIGINT NOT NULL, updated_by BIGINT NOT NULL,
 created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
 updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 UNIQUE(tenant_id,id), UNIQUE(tenant_id,code),
 FOREIGN KEY(tenant_id,created_by) REFERENCES memberships(tenant_id,id),
 FOREIGN KEY(tenant_id,updated_by) REFERENCES memberships(tenant_id,id)
);
CREATE TABLE partners (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, tenant_id BIGINT NOT NULL,
 kind ENUM('SUPPLIER','CUSTOMER') NOT NULL, code VARCHAR(48) NOT NULL, name VARCHAR(100) NOT NULL, address VARCHAR(200) NOT NULL,
 contact VARCHAR(48) NOT NULL, phone VARCHAR(32) NOT NULL, active BOOLEAN NOT NULL,
 INDEX(tenant_id,active,created_at),
 version INT NOT NULL DEFAULT 0,
 created_by BIGINT NOT NULL, updated_by BIGINT NOT NULL,
 created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
 updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 UNIQUE(tenant_id,id), UNIQUE(tenant_id,kind,code),
 FOREIGN KEY(tenant_id,created_by) REFERENCES memberships(tenant_id,id),
 FOREIGN KEY(tenant_id,updated_by) REFERENCES memberships(tenant_id,id)
);
CREATE TABLE purchase_orders (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, tenant_id BIGINT NOT NULL,
 order_no VARCHAR(40) NOT NULL, supplier_id BIGINT NOT NULL, warehouse_id BIGINT NOT NULL,
 supplier_name VARCHAR(100) NOT NULL, warehouse_name VARCHAR(100) NOT NULL,
 amount DECIMAL(18,2) NOT NULL CHECK(amount>=0), status VARCHAR(24) NOT NULL DEFAULT 'DRAFT',
 note VARCHAR(300) NOT NULL, INDEX(tenant_id,status,created_at), INDEX(tenant_id,created_by,id),
 FOREIGN KEY(tenant_id,supplier_id) REFERENCES partners(tenant_id,id),
 FOREIGN KEY(tenant_id,warehouse_id) REFERENCES warehouses(tenant_id,id),
 version INT NOT NULL DEFAULT 0,
 created_by BIGINT NOT NULL, updated_by BIGINT NOT NULL,
 created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
 updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 UNIQUE(tenant_id,id), UNIQUE(tenant_id,order_no),
 FOREIGN KEY(tenant_id,created_by) REFERENCES memberships(tenant_id,id),
 FOREIGN KEY(tenant_id,updated_by) REFERENCES memberships(tenant_id,id)
);

CREATE TABLE purchase_items (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, tenant_id BIGINT NOT NULL,
 order_id BIGINT NOT NULL, product_id BIGINT NOT NULL,
 sku VARCHAR(48) NOT NULL, name VARCHAR(100) NOT NULL, unit VARCHAR(12) NOT NULL,
 qty INT NOT NULL CHECK(qty>0), unit_price DECIMAL(18,2) NOT NULL CHECK(unit_price>=0),
 subtotal DECIMAL(18,2) NOT NULL, UNIQUE(tenant_id,id), UNIQUE(tenant_id,order_id,product_id),
 FOREIGN KEY(tenant_id,order_id) REFERENCES purchase_orders(tenant_id,id),
 FOREIGN KEY(tenant_id,product_id) REFERENCES products(tenant_id,id)
);
