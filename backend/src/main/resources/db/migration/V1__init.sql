-- PayGuard schema (PostgreSQL). Money is NUMERIC, never floating point.
create table merchants (
  id uuid primary key,
  name varchar(120) not null,
  environment varchar(20) not null,
  webhook_url varchar(300),
  created_at timestamptz not null
);

create table users (
  id uuid primary key,
  merchant_id uuid not null references merchants(id),
  email varchar(160) not null unique,
  password_hash varchar(100) not null,
  full_name varchar(120) not null,
  role varchar(30) not null,
  active boolean not null default true,
  created_at timestamptz not null,
  last_login_at timestamptz
);
create index idx_users_merchant on users(merchant_id);

create table refresh_tokens (
  id uuid primary key,
  user_id uuid not null references users(id),
  token_hash varchar(64) not null unique,
  expires_at timestamptz not null,
  revoked boolean not null default false,
  created_at timestamptz not null
);

create table audit_logs (
  id uuid primary key,
  merchant_id uuid,
  actor_id uuid,
  actor_email varchar(160),
  actor_role varchar(30),
  action varchar(60) not null,
  entity_type varchar(40),
  entity_id varchar(64),
  details varchar(500),
  ip varchar(64),
  correlation_id varchar(64),
  created_at timestamptz not null
);
create index idx_audit_merchant_created on audit_logs(merchant_id, created_at desc);

create table api_keys (
  id uuid primary key,
  merchant_id uuid not null references merchants(id),
  name varchar(80) not null,
  prefix varchar(16) not null,
  key_hash varchar(64) not null,
  created_by uuid,
  revoked boolean not null default false,
  created_at timestamptz not null
);

create table payments (
  id uuid primary key,
  merchant_id uuid not null references merchants(id),
  created_by uuid,
  created_by_name varchar(120),
  reference varchar(24) not null unique,
  amount numeric(19,2) not null,
  currency varchar(3) not null,
  description varchar(200),
  customer_ref varchar(64) not null,
  status varchar(20) not null,
  failure_reason varchar(200),
  idempotency_key varchar(80),
  correlation_id varchar(64),
  environment varchar(20) not null,
  gateway_ref varchar(60),
  fraud_score double precision,
  fraud_decision varchar(10),
  fraud_assessment_id uuid,
  reviewed_by_name varchar(120),
  created_at timestamptz not null,
  updated_at timestamptz not null
);
create index idx_payments_merchant_created on payments(merchant_id, created_at desc);
create index idx_payments_customer on payments(merchant_id, customer_ref, created_at);

create table payment_events (
  id uuid primary key,
  payment_id uuid not null references payments(id),
  type varchar(40) not null,
  message varchar(300),
  actor_name varchar(120),
  created_at timestamptz not null
);
create index idx_payment_events_payment on payment_events(payment_id, created_at);

-- Idempotency: the UNIQUE constraint is the source of truth (Redis only adds a fast in-flight lock).
create table idempotency_records (
  id uuid primary key,
  merchant_id uuid not null,
  idem_key varchar(80) not null,
  request_hash varchar(64) not null,
  payment_id uuid not null,
  created_at timestamptz not null,
  constraint uq_idempotency unique (merchant_id, idem_key)
);

-- Webhook de-duplication: one row per processed gateway event id.
create table webhook_events (
  event_id varchar(80) primary key,
  type varchar(60) not null,
  received_at timestamptz not null
);

create table fraud_assessments (
  id uuid primary key,
  merchant_id uuid not null,
  payment_id uuid not null unique,
  score double precision not null,
  decision varchar(10) not null,
  model_version varchar(30) not null,
  reasons varchar(600),
  features varchar(300),
  cache_hit boolean not null default false,
  review_status varchar(20) not null,
  reviewed_by uuid,
  reviewed_by_name varchar(120),
  reviewed_at timestamptz,
  review_note varchar(300),
  created_at timestamptz not null
);
create index idx_fraud_merchant_created on fraud_assessments(merchant_id, created_at desc);

create table notifications (
  id uuid primary key,
  merchant_id uuid not null,
  user_id uuid not null,
  type varchar(40) not null,
  title varchar(140) not null,
  message varchar(400),
  severity varchar(10) not null,
  is_read boolean not null default false,
  email_status varchar(20),
  link varchar(100),
  created_at timestamptz not null
);
create index idx_notifications_user on notifications(user_id, created_at desc);

create table settlements (
  id uuid primary key,
  merchant_id uuid not null,
  reference varchar(30) not null unique,
  currency varchar(3) not null,
  settlement_date date not null,
  gross_amount numeric(19,2) not null,
  fee_amount numeric(19,2) not null,
  net_amount numeric(19,2) not null,
  payment_count integer not null,
  created_at timestamptz not null
);

create table reconciliation_records (
  id uuid primary key,
  merchant_id uuid not null,
  settlement_id uuid,
  payment_id uuid not null unique,
  status varchar(20) not null,
  expected_amount numeric(19,2) not null,
  actual_amount numeric(19,2),
  difference numeric(19,2) not null,
  note varchar(200),
  created_at timestamptz not null
);
create index idx_recon_merchant on reconciliation_records(merchant_id, created_at desc);
