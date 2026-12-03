#!/usr/bin/env bash
#
# Destructive integration checks for the profiles migration.
#
# Run only against a disposable PostgreSQL/Supabase database that already has
# the auth.users table, the authenticated/anon roles, and auth.uid():
#
#   ANISCROLL_TEST_DATABASE_URL=postgres://... \
#   ANISCROLL_ALLOW_DESTRUCTIVE_DB_TESTS=1 \
#   supabase/tests/profiles_migration_test.sh
#
# This drops and recreates public.profiles several times.

set -euo pipefail

: "${ANISCROLL_TEST_DATABASE_URL:?Set ANISCROLL_TEST_DATABASE_URL to a disposable test database}"
if [ "${ANISCROLL_ALLOW_DESTRUCTIVE_DB_TESTS:-}" != "1" ]; then
    echo "Refusing to run: set ANISCROLL_ALLOW_DESTRUCTIVE_DB_TESTS=1 for a disposable database" >&2
    exit 2
fi
command -v psql >/dev/null 2>&1 || {
    echo "psql is required" >&2
    exit 2
}

migration="$(cd "$(dirname "$0")/.." && pwd)/migrations/20261130000100_aniscroll_profiles.sql"
psql_args=("$ANISCROLL_TEST_DATABASE_URL" -X -v ON_ERROR_STOP=1 -q)
log="$(mktemp)"
trap 'rm -f "$log"' EXIT

run_sql() {
    psql "${psql_args[@]}" -c "$1" >/dev/null
}

run_migration() {
    psql "${psql_args[@]}" -f "$migration"
}

expect_failure() {
    local name="$1"
    local expected="$2"
    shift 2

    if "$@" >"$log" 2>&1; then
        echo "FAIL: $name unexpectedly succeeded" >&2
        cat "$log" >&2
        exit 1
    fi
    if ! grep -q "$expected" "$log"; then
        echo "FAIL: $name failed for an unexpected reason" >&2
        cat "$log" >&2
        exit 1
    fi
    echo "PASS: $name"
}

preflight="$(psql "${psql_args[@]}" -tAc "
    select
        to_regclass('auth.users') is not null
        and to_regprocedure('auth.uid()') is not null
        and exists (select 1 from pg_roles where rolname = 'authenticated')
        and exists (select 1 from pg_roles where rolname = 'anon')
")"
if [ "$preflight" != "t" ]; then
    echo "Test database is missing auth.users, auth.uid(), authenticated, or anon" >&2
    exit 2
fi

reset_profiles() {
    run_sql "drop table if exists public.profiles cascade"
    run_migration
}

# Fresh apply and an idempotent rerun.
reset_profiles
run_migration
echo "PASS: fresh apply and rerun"

# A length check that merely contains "64" or "640" must not pass.
reset_profiles
run_sql "
    alter table public.profiles drop constraint profiles_visible_id_valid;
    alter table public.profiles add constraint profiles_visible_id_valid
        check (visible_id = btrim(visible_id) and char_length(visible_id) between 1 and 640);
"
expect_failure "oversized visible_id check" "incompatible visible_id constraint" run_migration

# An over-permissive SELECT policy must not pass just because it mentions the
# right table and role.
reset_profiles
run_sql "
    drop policy profiles_select_own on public.profiles;
    create policy profiles_select_own on public.profiles
        as permissive for select to authenticated using (true);
"
expect_failure "over-permissive select policy" "incompatible select policy" run_migration

# The insert command, permissive mode, role set, and expression all matter.
reset_profiles
run_sql "
    drop policy profiles_insert_own on public.profiles;
    create policy profiles_insert_own on public.profiles
        as restrictive for insert to anon with check ((select auth.uid()) = user_id);
"
expect_failure "wrong insert policy shape" "incompatible insert policy" run_migration

# A same-named but differently-shaped unique index must fail.
reset_profiles
run_sql "
    drop index public.profiles_visible_id_key;
    create index profiles_visible_id_key on public.profiles (created_at);
"
expect_failure "wrong unique index" "incompatible unique index" run_migration

# A NOT VALID foreign key must be rejected because its validation status is part
# of the required shape.
reset_profiles
run_sql "
    alter table public.profiles drop constraint profiles_user_id_fkey;
    alter table public.profiles add constraint profiles_user_id_fkey
        foreign key (user_id) references auth.users (id) on delete cascade not valid;
"
expect_failure "unvalidated foreign key" "incompatible foreign key" run_migration

# An exact but unvalidated check constraint can be safely repaired.
reset_profiles
run_sql "
    alter table public.profiles drop constraint profiles_visible_id_valid;
    alter table public.profiles add constraint profiles_visible_id_valid
        check (visible_id = btrim(visible_id) and char_length(visible_id) between 1 and 64) not valid;
"
run_migration
validated="$(psql "${psql_args[@]}" -tAc "
    select convalidated
    from pg_constraint
    where conrelid = 'public.profiles'::regclass
      and conname = 'profiles_visible_id_valid'
")"
if [ "$validated" != "t" ]; then
    echo "FAIL: exact NOT VALID check constraint was not validated" >&2
    exit 1
fi
echo "PASS: exact NOT VALID check constraint is validated"

echo "All migration integration checks passed"
