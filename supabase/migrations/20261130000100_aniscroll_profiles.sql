-- AniScroll public profile identity.
--
-- auth.users.id is the backend identity. visible_id is a public handle only and
-- is never used as an authentication secret or recovery proof.
--
-- This migration is safe to rerun after a partial apply. It validates an
-- existing table instead of silently accepting an incompatible one, then
-- recreates only the missing index/RLS/policy pieces.

begin;

-- Expected definitions are built by PostgreSQL itself on a temporary table so
-- validation compares the same canonical expression text the server uses for
-- the real objects. This avoids substring checks such as matching "64" in
-- "640" or accepting a policy that merely mentions auth.uid() and user_id.
create temp table __aniscroll_profiles_expected (
    user_id uuid default auth.uid(),
    visible_id text,
    created_at timestamptz default now(),
    constraint profiles_visible_id_valid
        check (
            visible_id = btrim(visible_id)
            and char_length(visible_id) between 1 and 64
        )
) on commit drop;

create policy __aniscroll_expected_select
    on __aniscroll_profiles_expected
    as permissive
    for select
    to authenticated
    using ((select auth.uid()) = user_id);

create policy __aniscroll_expected_insert
    on __aniscroll_profiles_expected
    as permissive
    for insert
    to authenticated
    with check ((select auth.uid()) = user_id);

-- Refuse an existing object that is not a regular table, and verify that an
-- existing table has exactly the columns this migration owns.
do $aniscroll$
declare
    expected_user_id_default text;
    expected_created_at_default text;
begin
    select pg_get_expr(d.adbin, d.adrelid)
    into expected_user_id_default
    from pg_attrdef d
    join pg_attribute a
      on a.attrelid = d.adrelid
     and a.attnum = d.adnum
    where d.adrelid = '__aniscroll_profiles_expected'::regclass
      and a.attname = 'user_id';

    select pg_get_expr(d.adbin, d.adrelid)
    into expected_created_at_default
    from pg_attrdef d
    join pg_attribute a
      on a.attrelid = d.adrelid
     and a.attnum = d.adnum
    where d.adrelid = '__aniscroll_profiles_expected'::regclass
      and a.attname = 'created_at';

    if expected_user_id_default is null or expected_created_at_default is null then
        raise exception 'Unable to determine the expected public.profiles defaults';
    end if;

    if exists (
        select 1
        from pg_class c
        join pg_namespace n on n.oid = c.relnamespace
        where n.nspname = 'public'
          and c.relname = 'profiles'
          and c.relkind <> 'r'
    ) then
        raise exception 'public.profiles exists but is not a regular table';
    end if;

    if to_regclass('public.profiles') is not null then
        if (
            select count(*)
            from information_schema.columns
            where table_schema = 'public'
              and table_name = 'profiles'
        ) <> 3 then
            raise exception 'public.profiles exists with an incompatible column set';
        end if;

        if not exists (
            select 1
            from information_schema.columns
            where table_schema = 'public'
              and table_name = 'profiles'
              and column_name = 'user_id'
              and data_type = 'uuid'
              and is_nullable = 'NO'
        ) or not exists (
            select 1
            from information_schema.columns
            where table_schema = 'public'
              and table_name = 'profiles'
              and column_name = 'visible_id'
              and data_type = 'text'
              and is_nullable = 'NO'
        ) or not exists (
            select 1
            from information_schema.columns
            where table_schema = 'public'
              and table_name = 'profiles'
              and column_name = 'created_at'
              and data_type = 'timestamp with time zone'
              and is_nullable = 'NO'
        ) then
            raise exception 'public.profiles exists with incompatible columns';
        end if;

        if not exists (
            select 1
            from pg_attrdef d
            join pg_attribute a
              on a.attrelid = d.adrelid
             and a.attnum = d.adnum
            where d.adrelid = 'public.profiles'::regclass
              and a.attname = 'user_id'
              and pg_get_expr(d.adbin, d.adrelid) = expected_user_id_default
        ) then
            raise exception 'public.profiles.user_id has an incompatible default';
        end if;

        if not exists (
            select 1
            from pg_attrdef d
            join pg_attribute a
              on a.attrelid = d.adrelid
             and a.attnum = d.adnum
            where d.adrelid = 'public.profiles'::regclass
              and a.attname = 'created_at'
              and pg_get_expr(d.adbin, d.adrelid) = expected_created_at_default
        ) then
            raise exception 'public.profiles.created_at has an incompatible default';
        end if;
    end if;
end
$aniscroll$;

create table if not exists public.profiles (
    user_id uuid primary key default auth.uid()
        references auth.users (id) on delete cascade,
    visible_id text not null,
    created_at timestamptz not null default now(),
    constraint profiles_visible_id_valid
        check (
            visible_id = btrim(visible_id)
            and char_length(visible_id) between 1 and 64
        )
);

-- A compatible table must still be keyed and owned correctly. These objects are
-- created atomically with the table above, so a missing/wrong one means the
-- pre-existing object is not ours and should fail loudly.
do $aniscroll$
begin
    if not exists (
        select 1
        from pg_constraint c
        where c.conrelid = 'public.profiles'::regclass
          and c.contype = 'p'
          and (
              select array_agg(a.attname::text order by k.ord)
              from unnest(c.conkey) with ordinality as k(attnum, ord)
              join pg_attribute a
                on a.attrelid = c.conrelid
               and a.attnum = k.attnum
          ) = array['user_id']::text[]
    ) then
        raise exception 'public.profiles has an incompatible primary key';
    end if;

    if not exists (
        select 1
        from pg_constraint c
        where c.conrelid = 'public.profiles'::regclass
          and c.contype = 'f'
          and c.confrelid = 'auth.users'::regclass
          and c.confdeltype = 'c'
          and c.convalidated
          and (
              select array_agg(a.attname::text order by k.ord)
              from unnest(c.conkey) with ordinality as k(attnum, ord)
              join pg_attribute a
                on a.attrelid = c.conrelid
               and a.attnum = k.attnum
          ) = array['user_id']::text[]
          and (
              select array_agg(a.attname::text order by k.ord)
              from unnest(c.confkey) with ordinality as k(attnum, ord)
              join pg_attribute a
                on a.attrelid = c.confrelid
               and a.attnum = k.attnum
          ) = array['id']::text[]
    ) then
        raise exception 'public.profiles has an incompatible foreign key';
    end if;
end
$aniscroll$;

-- Recover an existing but incomplete check constraint without replacing a
-- constraint that has the right name but a different definition.
do $aniscroll$
declare
    expected_check_expression text;
begin
    select pg_get_expr(c.conbin, c.conrelid)
    into expected_check_expression
    from pg_constraint c
    where c.conrelid = '__aniscroll_profiles_expected'::regclass
      and c.conname = 'profiles_visible_id_valid'
      and c.contype = 'c';

    if expected_check_expression is null then
        raise exception 'Unable to determine the expected visible_id constraint';
    end if;

    if exists (
        select 1
        from pg_constraint c
        where c.conrelid = 'public.profiles'::regclass
          and c.conname = 'profiles_visible_id_valid'
    ) then
        if not exists (
            select 1
            from pg_constraint c
            where c.conrelid = 'public.profiles'::regclass
              and c.conname = 'profiles_visible_id_valid'
              and c.contype = 'c'
              and pg_get_expr(c.conbin, c.conrelid) = expected_check_expression
        ) then
            raise exception 'public.profiles has an incompatible visible_id constraint';
        end if;

        if not exists (
            select 1
            from pg_constraint c
            where c.conrelid = 'public.profiles'::regclass
              and c.conname = 'profiles_visible_id_valid'
              and c.contype = 'c'
              and c.convalidated
        ) then
            alter table public.profiles validate constraint profiles_visible_id_valid;
        end if;
    else
        alter table public.profiles
            add constraint profiles_visible_id_valid
            check (
                visible_id = btrim(visible_id)
                and char_length(visible_id) between 1 and 64
            );
    end if;
end
$aniscroll$;

-- If a partial apply left an invalid index with the exact expected definition,
-- replace it. A differently-shaped index with this name is never dropped; it is
-- rejected by the validation block below.
do $aniscroll$
declare
    index_oid oid;
begin
    select idx.oid
    into index_oid
    from pg_class idx
    join pg_namespace n on n.oid = idx.relnamespace
    where n.nspname = 'public'
      and idx.relname = 'profiles_visible_id_key'
      and idx.relkind = 'i';

    if index_oid is not null then
        if not exists (
            select 1
            from pg_index i
            where i.indexrelid = index_oid
              and i.indrelid = 'public.profiles'::regclass
              and i.indisunique
              and i.indnkeyatts = 1
              and i.indnatts = 1
              and pg_get_indexdef(i.indexrelid, 1, true) = 'visible_id'
              and i.indpred is null
              and i.indexprs is null
        ) then
            raise exception 'public.profiles has an incompatible unique index';
        end if;

        if not exists (
            select 1
            from pg_index i
            where i.indexrelid = index_oid
              and i.indisvalid
              and i.indisready
        ) and not exists (
            select 1
            from pg_constraint c
            where c.conindid = index_oid
        ) then
            execute 'drop index public.profiles_visible_id_key';
        end if;
    end if;
end
$aniscroll$;

create unique index if not exists profiles_visible_id_key
    on public.profiles (visible_id);

do $aniscroll$
begin
    if not exists (
        select 1
        from pg_index i
        join pg_class idx on idx.oid = i.indexrelid
        join pg_namespace n on n.oid = idx.relnamespace
        where n.nspname = 'public'
          and idx.relname = 'profiles_visible_id_key'
          and i.indrelid = 'public.profiles'::regclass
          and i.indisunique
          and i.indisvalid
          and i.indisready
          and i.indnkeyatts = 1
          and i.indnatts = 1
          and pg_get_indexdef(i.indexrelid, 1, true) = 'visible_id'
          and i.indpred is null
          and i.indexprs is null
    ) then
        raise exception 'public.profiles has an incompatible unique index';
    end if;
end
$aniscroll$;

alter table public.profiles enable row level security;
alter table public.profiles force row level security;

revoke all on table public.profiles from public;
revoke all on table public.profiles from anon;
revoke all on table public.profiles from authenticated;

grant select, insert on table public.profiles to authenticated;

-- Validate the full policy shape (command, role set, permissive mode, and exact
-- expression). Existing policies with our names must match; unrelated policies
-- are rejected rather than silently left in place.
do $aniscroll$
declare
    expected_select_qual text;
    expected_select_check text;
    expected_insert_qual text;
    expected_insert_check text;
    authenticated_oid oid;
begin
    select pg_get_expr(p.polqual, p.polrelid),
           pg_get_expr(p.polwithcheck, p.polrelid)
    into expected_select_qual, expected_select_check
    from pg_policy p
    where p.polrelid = '__aniscroll_profiles_expected'::regclass
      and p.polname = '__aniscroll_expected_select';

    select pg_get_expr(p.polqual, p.polrelid),
           pg_get_expr(p.polwithcheck, p.polrelid)
    into expected_insert_qual, expected_insert_check
    from pg_policy p
    where p.polrelid = '__aniscroll_profiles_expected'::regclass
      and p.polname = '__aniscroll_expected_insert';

    if expected_select_qual is null
        or expected_select_check is not null
        or expected_insert_qual is not null
        or expected_insert_check is null then
        raise exception 'Unable to determine the expected public.profiles policies';
    end if;

    select oid
    into authenticated_oid
    from pg_roles
    where rolname = 'authenticated';

    if authenticated_oid is null then
        raise exception 'The authenticated role is missing';
    end if;

    if exists (
        select 1
        from pg_policy p
        where p.polrelid = 'public.profiles'::regclass
          and p.polname = 'profiles_select_own'
    ) then
        if not exists (
            select 1
            from pg_policy p
            where p.polrelid = 'public.profiles'::regclass
              and p.polname = 'profiles_select_own'
              and p.polcmd = 'r'
              and p.polpermissive
              and p.polroles = array[authenticated_oid]
              and pg_get_expr(p.polqual, p.polrelid) is not distinct from expected_select_qual
              and p.polwithcheck is null
        ) then
            raise exception 'public.profiles has an incompatible select policy';
        end if;
    else
        execute 'create policy "profiles_select_own" on public.profiles as permissive for select to authenticated using ((select auth.uid()) = user_id)';
    end if;

    if exists (
        select 1
        from pg_policy p
        where p.polrelid = 'public.profiles'::regclass
          and p.polname = 'profiles_insert_own'
    ) then
        if not exists (
            select 1
            from pg_policy p
            where p.polrelid = 'public.profiles'::regclass
              and p.polname = 'profiles_insert_own'
              and p.polcmd = 'a'
              and p.polpermissive
              and p.polroles = array[authenticated_oid]
              and p.polqual is null
              and pg_get_expr(p.polwithcheck, p.polrelid) is not distinct from expected_insert_check
        ) then
            raise exception 'public.profiles has an incompatible insert policy';
        end if;
    else
        execute 'create policy "profiles_insert_own" on public.profiles as permissive for insert to authenticated with check ((select auth.uid()) = user_id)';
    end if;

    if exists (
        select 1
        from pg_policy p
        where p.polrelid = 'public.profiles'::regclass
          and p.polname not in ('profiles_select_own', 'profiles_insert_own')
    ) then
        raise exception 'public.profiles has unexpected row level security policies';
    end if;
end
$aniscroll$;

commit;
