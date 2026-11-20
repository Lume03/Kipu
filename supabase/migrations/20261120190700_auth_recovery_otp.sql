CREATE FUNCTION public.auth_otp_begin_recovery_send(p_ip_key text, p_email text)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  r jsonb;
  s jsonb;
  h bytea := extensions.digest(pg_catalog.convert_to(pg_catalog.lower(pg_catalog.btrim(p_email)), 'UTF8'), 'sha256');
BEGIN
  r := public.consume_auth_rate_bucket('resend-otp:ip:' || p_ip_key, 900, 60, 1);
  IF (r->>'allowed')::boolean THEN
    r := public.consume_auth_rate_bucket('resend-otp:id:' || p_email, 900, 60, 1);
  END IF;
  IF (r->>'allowed')::boolean THEN
    -- Reserve the first send atomically without charging one of the five resend slots.
    INSERT INTO private.auth_otp_guards AS g (email_hash, last_sent_at)
      VALUES (h, pg_catalog.clock_timestamp())
      ON CONFLICT (email_hash) DO UPDATE SET last_sent_at = EXCLUDED.last_sent_at
      WHERE g.last_sent_at IS NULL AND cardinality(g.resend_times) = 0;
    IF FOUND THEN
      s := pg_catalog.jsonb_build_object('allowed', true, 'retry_after_seconds', 0);
    ELSE
      s := public.auth_otp_consume_resend(p_email);
    END IF;
  END IF;
  RETURN pg_catalog.jsonb_build_object('rate', r, 'slot', s);
END $$;

REVOKE ALL ON FUNCTION public.auth_otp_begin_recovery_send(text, text) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.auth_otp_begin_recovery_send(text, text) TO service_role;

-- Account deletion must also remove the new purpose-specific recovery guards.
CREATE OR REPLACE FUNCTION public.purge_account_data(p_user_id uuid,p_request_id uuid,p_secret_hash text)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE r private.account_deletion_requests%ROWTYPE; t text; email text; remaining boolean; tokens text[];
BEGIN
  IF p_user_id IS NULL OR p_request_id IS NULL OR p_secret_hash !~ '^[a-f0-9]{64}$' OR p_secret_hash IS NULL THEN
    RAISE EXCEPTION 'Invalid deletion request';
  END IF;
  PERFORM pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended(p_user_id::text,6));
  SELECT * INTO r FROM private.account_deletion_requests WHERE request_id=p_request_id FOR UPDATE;
  IF FOUND THEN
    IF r.secret_hash<>p_secret_hash OR (r.user_id IS NOT NULL AND r.user_id<>p_user_id) THEN RAISE EXCEPTION 'Request mismatch'; END IF;
    RETURN jsonb_build_object('state',r.state);
  END IF;
  IF EXISTS (SELECT 1 FROM private.account_deletion_requests WHERE user_id=p_user_id) THEN
    RETURN jsonb_build_object('state','in_progress');
  END IF;
  SELECT u.email INTO email FROM auth.users u WHERE u.id=p_user_id FOR UPDATE;
  IF NOT FOUND THEN RAISE EXCEPTION 'User absent without deletion receipt'; END IF;
  INSERT INTO private.account_deletion_requests VALUES(p_request_id,p_secret_hash,p_user_id,'deleting',clock_timestamp(),NULL);
  PERFORM pg_catalog.set_config('kipu.deleting_account',p_user_id::text,true);
  SELECT array_agg(purchase_token_hash) INTO tokens FROM public.billing_purchases WHERE user_id=p_user_id;
  -- RTDN can arrive before it has been associated to Auth. Remove such receipts
  -- by verified purchase ownership as well, before deleting the purchase itself.
  DELETE FROM internal.billing_reconciliation_jobs WHERE user_id IS NULL AND purchase_token_hash=ANY(tokens);
  DELETE FROM internal.billing_event_receipts WHERE user_id IS NULL AND purchase_token_hash=ANY(tokens);
  DELETE FROM internal.billing_events WHERE user_id IS NULL AND purchase_token_hash=ANY(tokens);
  -- Leaf-first, including operational tables. Each statement deletes one partition;
  -- all self-references are removed in that same statement. Never disable FK triggers.
  FOREACH t IN ARRAY ARRAY[
    'internal.billing_reconciliation_jobs','internal.billing_event_receipts','internal.billing_events',
    'internal.movement_ledger_aliases','internal.movement_ledger_effects','public.movement_official_revisions',
    'public.transaction_revisions','public.credit_payment_allocations','public.transaction_links',
    'public.credit_installments','public.debt_events','public.debt_installments','public.debts',
    'public.goal_events','public.goals','internal.ledger_entries','public.import_candidates',
    'public.transactions','public.financial_movements','public.card_personal_teas','public.cards',
    'public.budget_periods','public.budget_tombstones','public.budgets',
    'public.merchant_category_preferences','public.merchant_alias_rules','public.merchant_rules',
    'public.category_conflicts','public.category_presentations','public.merchant_services','public.categories',
    'public.accounts','public.recurrences','public.app_notifications','public.user_devices',
    'public.billing_purchases','public.plan_preferences','public.profiles',
    'private.plan_quota_selection_items','private.plan_quota_selection_heads','private.plan_quota_selection_receipts',
    'private.plan_selection_heads','private.plan_selection_receipts','private.trial_eligibility_snapshots',
    'private.profile_preference_receipts','internal.command_receipts','internal.sync_changes',
    'internal.dev_plan_receipts','internal.developer_entitlements','internal.developer_entitlement_audit',
    'internal.test_plan_overrides','internal.test_plan_override_audit',
    'internal.merchant_search_access','internal.merchant_discovery_events'
  ] LOOP EXECUTE format('DELETE FROM %s WHERE user_id=$1',t) USING p_user_id; END LOOP;
  -- Shared catalog audit is retained without attribution; catalogs are not user data.
  UPDATE internal.merchant_catalog_audit SET added_by=NULL WHERE added_by=p_user_id;
  UPDATE internal.test_plan_overrides SET created_by='account-deleted' WHERE created_by=p_user_id::text;
  UPDATE internal.test_plan_overrides SET updated_by='account-deleted' WHERE updated_by=p_user_id::text;
  UPDATE internal.test_plan_override_audit SET actor='account-deleted' WHERE actor=p_user_id::text;
  UPDATE internal.developer_entitlement_audit SET actor='account-deleted' WHERE actor=p_user_id::text;
  UPDATE internal.developer_entitlements SET granted_by='account-deleted' WHERE granted_by=p_user_id::text;
  DELETE FROM private.auth_otp_guards WHERE email_hash IN (
    extensions.digest(convert_to(lower(btrim(email)),'UTF8'),'sha256'),
    extensions.digest(convert_to('recovery:' || lower(btrim(email)),'UTF8'),'sha256')
  );
  -- Identity buckets are SHA256(operation || ':id:' || normalized email); IP/global
  -- buckets cannot be attributed to one user and expire under existing rate policy.
  DELETE FROM private.registration_rate_buckets WHERE bucket_hash IN (
    SELECT extensions.digest(convert_to(op || ':id:' || lower(btrim(email)),'UTF8'),'sha256')
    FROM unnest(ARRAY['register','login','recovery','verify-otp','resend-otp']) op
    UNION ALL
    SELECT extensions.digest(convert_to(op || ':id:recovery:' || lower(btrim(email)),'UTF8'),'sha256')
    FROM unnest(ARRAY['verify-otp','resend-otp']) op
  );
  -- Fail closed if a future user-owned table was added without updating this inventory.
  FOR t IN SELECT format('%I.%I',n.nspname,c.relname) FROM pg_class c
    JOIN pg_namespace n ON n.oid=c.relnamespace
    JOIN pg_attribute a ON a.attrelid=c.oid AND a.attname='user_id' AND NOT a.attisdropped
    WHERE n.nspname IN ('public','private','internal') AND c.relkind='r'
      AND a.atttypid='uuid'::regtype AND c.relname<>'account_deletion_requests'
  LOOP
    EXECUTE format('SELECT EXISTS(SELECT 1 FROM %s WHERE user_id=$1)',t) INTO remaining USING p_user_id;
    IF remaining THEN RAISE EXCEPTION 'Unpurged user data in %',t; END IF;
  END LOOP;
  UPDATE private.account_deletion_requests SET state='data_deleted' WHERE request_id=p_request_id;
  PERFORM pg_catalog.set_config('kipu.deleting_account','',true);
  RETURN jsonb_build_object('state','data_deleted');
END $$;
