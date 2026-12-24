CREATE TABLE users (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, email VARCHAR(180) NOT NULL UNIQUE,
 password_hash VARCHAR(100) NOT NULL, active BOOLEAN NOT NULL DEFAULT TRUE,
 created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE tenants (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, code VARCHAR(36) NOT NULL UNIQUE,
 name VARCHAR(80) NOT NULL, active BOOLEAN NOT NULL DEFAULT TRUE,
 created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE memberships (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, tenant_id BIGINT NOT NULL, user_id BIGINT NOT NULL,
 active BOOLEAN NOT NULL DEFAULT TRUE, created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
 UNIQUE(tenant_id,id), UNIQUE(tenant_id,user_id),
 FOREIGN KEY(tenant_id) REFERENCES tenants(id), FOREIGN KEY(user_id) REFERENCES users(id)
);
CREATE TABLE roles (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, tenant_id BIGINT NOT NULL, code VARCHAR(36) NOT NULL,
 name VARCHAR(32) NOT NULL, UNIQUE(tenant_id,id), UNIQUE(tenant_id,code), UNIQUE(tenant_id,name),
 FOREIGN KEY(tenant_id) REFERENCES tenants(id)
);
CREATE TABLE permissions(code VARCHAR(32) PRIMARY KEY);
INSERT INTO permissions VALUES ('org.manage'),('product.read'),('product.write');
CREATE TABLE role_permissions (
 tenant_id BIGINT NOT NULL, role_id BIGINT NOT NULL, permission VARCHAR(32) NOT NULL,
 PRIMARY KEY(tenant_id,role_id,permission),
 FOREIGN KEY(tenant_id,role_id) REFERENCES roles(tenant_id,id),
 FOREIGN KEY(permission) REFERENCES permissions(code)
);
CREATE TABLE member_roles (
 tenant_id BIGINT NOT NULL, member_id BIGINT NOT NULL, role_id BIGINT NOT NULL,
 PRIMARY KEY(tenant_id,member_id,role_id),
 FOREIGN KEY(tenant_id,member_id) REFERENCES memberships(tenant_id,id),
 FOREIGN KEY(tenant_id,role_id) REFERENCES roles(tenant_id,id)
);
CREATE TABLE products (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, tenant_id BIGINT NOT NULL,
 sku VARCHAR(48) NOT NULL, name VARCHAR(100) NOT NULL, unit VARCHAR(12) NOT NULL,
 active BOOLEAN NOT NULL, version INT NOT NULL DEFAULT 0,
 created_by BIGINT NOT NULL, updated_by BIGINT NOT NULL,
 created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
 updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 UNIQUE(tenant_id,id), UNIQUE(tenant_id,sku), INDEX(tenant_id,active,created_at),
 FOREIGN KEY(tenant_id,created_by) REFERENCES memberships(tenant_id,id),
 FOREIGN KEY(tenant_id,updated_by) REFERENCES memberships(tenant_id,id)
);
