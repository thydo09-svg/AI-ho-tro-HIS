  create table if not exists public.mtg_test_drafts (
 doctor text not null check (doctor ~ '^BS00[1-6]$'), visit_id text not null,
 slot bigint not null, raw text not null, soap jsonb not null, reviewed boolean not null default false,
 revision integer not null default 1, created_at timestamptz not null default now(), primary key(doctor,visit_id)
);
alter table public.mtg_test_drafts enable row level security;
revoke all on public.mtg_test_drafts from anon, authenticated;
grant select,insert,update,delete on public.mtg_test_drafts to service_role;
-- Enable pg_cron in Supabase first; run separately if unavailable.
select cron.schedule('mtg-test-cleanup','0 * * * *', $$delete from public.mtg_test_drafts where created_at <= now()-interval '48 hours'$$);
