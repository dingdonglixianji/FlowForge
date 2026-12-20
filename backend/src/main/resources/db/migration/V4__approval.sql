CREATE TABLE workflow_versions (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, tenant_id BIGINT NOT NULL, design JSON NOT NULL,
 version INT, definition_id VARCHAR(80), created_by BIGINT NOT NULL, published_by BIGINT,
 created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, published_at TIMESTAMP NULL,
 UNIQUE(tenant_id,id), UNIQUE(tenant_id,version), UNIQUE(tenant_id,definition_id),
 FOREIGN KEY(tenant_id,created_by) REFERENCES memberships(tenant_id,id),
 FOREIGN KEY(tenant_id,published_by) REFERENCES memberships(tenant_id,id)
);
CREATE TABLE approval_runs (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, tenant_id BIGINT NOT NULL, order_id BIGINT NOT NULL,
 workflow_id BIGINT NOT NULL, round_no INT NOT NULL, instance_id VARCHAR(80) NOT NULL,
 snapshot JSON NOT NULL, status VARCHAR(24) NOT NULL, created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
 UNIQUE(tenant_id,id), UNIQUE(tenant_id,order_id,round_no), UNIQUE(tenant_id,instance_id),
 FOREIGN KEY(tenant_id,order_id) REFERENCES purchase_orders(tenant_id,id),
 FOREIGN KEY(tenant_id,workflow_id) REFERENCES workflow_versions(tenant_id,id)
);
CREATE TABLE approval_tasks (
 tenant_id BIGINT NOT NULL, task_id VARCHAR(80) NOT NULL, run_id BIGINT NOT NULL,
 role_id BIGINT NOT NULL, role_name VARCHAR(32) NOT NULL, active BOOLEAN NOT NULL DEFAULT TRUE,
 PRIMARY KEY(tenant_id,task_id), INDEX(tenant_id,role_id,active),
 FOREIGN KEY(tenant_id,run_id) REFERENCES approval_runs(tenant_id,id),
 FOREIGN KEY(tenant_id,role_id) REFERENCES roles(tenant_id,id)
);
CREATE TABLE approval_actions (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, tenant_id BIGINT NOT NULL, run_id BIGINT NOT NULL,
 actor BIGINT NOT NULL, action VARCHAR(24) NOT NULL, task_id VARCHAR(80), comment VARCHAR(500) NOT NULL,
 created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(tenant_id,run_id) REFERENCES approval_runs(tenant_id,id),
 FOREIGN KEY(tenant_id,actor) REFERENCES memberships(tenant_id,id),
 FOREIGN KEY(tenant_id,task_id) REFERENCES approval_tasks(tenant_id,task_id),
 INDEX(tenant_id,actor,action)
);
CREATE TABLE notifications (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, tenant_id BIGINT NOT NULL, recipient BIGINT NOT NULL,
 message VARCHAR(240) NOT NULL, created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, read_at TIMESTAMP NULL,
 FOREIGN KEY(tenant_id,recipient) REFERENCES memberships(tenant_id,id)
);
CREATE TABLE audit_logs (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, tenant_id BIGINT NOT NULL, actor BIGINT NOT NULL,
 action VARCHAR(40) NOT NULL, resource VARCHAR(100) NOT NULL, trace_id VARCHAR(36) NOT NULL,
 created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(tenant_id,actor) REFERENCES memberships(tenant_id,id)
);
