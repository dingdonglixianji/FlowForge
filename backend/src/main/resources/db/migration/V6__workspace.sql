INSERT INTO permissions VALUES ('audit.read');
INSERT INTO role_permissions(tenant_id,role_id,permission)
SELECT tenant_id,id,'audit.read' FROM roles WHERE code IN ('ADMIN','AUDIT');
CREATE INDEX ix_notice_inbox ON notifications(tenant_id,recipient,id);
CREATE INDEX ix_audit_recent ON audit_logs(tenant_id,id);
CREATE INDEX ix_stock_week ON stock_movements(tenant_id,created_at);
