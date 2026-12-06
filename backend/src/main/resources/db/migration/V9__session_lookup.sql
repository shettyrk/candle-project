create index auth_tokens_family_expiry on auth_tokens(family,expires_at);
create index auth_tokens_active_by_user on auth_tokens(user_id,purpose,expires_at) where not consumed;
create index audit_log_recent on audit_logs(created_at desc,id desc);
