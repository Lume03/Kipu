-- Account card metadata and Free quota handling for transport.
BEGIN;

ALTER TABLE public.accounts ADD COLUMN card_last_four text
    CONSTRAINT accounts_card_last_four_format CHECK (card_last_four IS NULL OR card_last_four ~ '^[0-9]{4}$');

CREATE OR REPLACE FUNCTION internal.validate_account_preset_compatibility()
RETURNS trigger
LANGUAGE plpgsql
SET search_path = ''
AS $$
BEGIN
    IF NEW.account_type::text = 'CASH' AND NEW.preset_id IS DISTINCT FROM 'CASH' THEN
        RAISE EXCEPTION 'INVALID_REQUEST: CASH accounts must use the CASH preset';
    END IF;

    IF NEW.account_type::text IN ('SAVINGS', 'BANK')
        AND (NEW.preset_id IS NULL OR NEW.preset_id NOT IN ('BCP', 'BBVA', 'INTERBANK', 'SCOTIABANK', 'BANCO_NACION', 'GENERIC')) THEN
        RAISE EXCEPTION 'INVALID_REQUEST: Savings and bank accounts require a bank preset';
    END IF;

    IF NEW.account_type::text = 'WALLET' AND (NEW.preset_id IS NULL OR NEW.preset_id NOT IN ('YAPE', 'PLIN', 'ASTROPAY', 'ASTROPAY_GLOBAL', 'LEMON')) THEN
        RAISE EXCEPTION 'INVALID_REQUEST: Wallet accounts require a wallet preset';
    END IF;

    IF NEW.account_type = 'TRANSPORT_CARD'
        AND (NEW.preset_id IS NULL OR NEW.preset_id NOT IN ('LINEA_1', 'METROPOLITANO', 'LIMA_PASS', 'TIT')) THEN
        RAISE EXCEPTION 'INVALID_REQUEST: Transport cards require a transport preset';
    END IF;

    IF NEW.account_type = 'TRANSPORT_CARD' OR NEW.preset_id = 'LEMON' THEN
        IF NEW.currency_code <> 'PEN' THEN
            RAISE EXCEPTION 'INVALID_REQUEST: Transport cards and Lemon Cash require PEN';
        END IF;
    ELSIF NEW.preset_id IN ('ASTROPAY', 'ASTROPAY_GLOBAL') AND NEW.currency_code NOT IN ('PEN', 'USD') THEN
        RAISE EXCEPTION 'INVALID_REQUEST: AstroPay currency must be PEN or USD';
    END IF;

    IF NEW.preset_id IN ('ASTROPAY', 'ASTROPAY_GLOBAL', 'LEMON', 'LINEA_1', 'METROPOLITANO', 'LIMA_PASS', 'TIT')
        AND NEW.account_type NOT IN ('TRANSPORT_CARD', 'WALLET') THEN
        RAISE EXCEPTION 'INVALID_REQUEST: Account type does not support this preset';
    END IF;

    IF NEW.account_type = 'WALLET' AND NEW.preset_id IN ('ASTROPAY', 'ASTROPAY_GLOBAL', 'LEMON') THEN
        IF NEW.card_last_four IS NULL THEN
            RAISE EXCEPTION 'INVALID_REQUEST: Card last four digits are required';
        END IF;
    ELSIF NEW.card_last_four IS NOT NULL THEN
        RAISE EXCEPTION 'INVALID_REQUEST: This account cannot store card digits';
    END IF;

    IF NEW.linked_account_id IS NOT NULL THEN
        IF NEW.account_type <> 'WALLET' OR COALESCE(NEW.preset_id, '') NOT IN ('YAPE', 'PLIN') THEN
            RAISE EXCEPTION 'INVALID_WALLET_AFFILIATION: Only Yape and Plin can be affiliated';
        END IF;
        IF TG_OP = 'INSERT' OR NEW.linked_account_id IS DISTINCT FROM OLD.linked_account_id
            OR NEW.preset_id IS DISTINCT FROM OLD.preset_id OR NEW.currency_code IS DISTINCT FROM OLD.currency_code THEN
            IF NOT EXISTS (
                SELECT 1 FROM public.accounts a
                WHERE a.id = NEW.linked_account_id AND a.user_id = NEW.user_id
                    AND a.account_type IN ('BANK', 'SAVINGS') AND NOT a.is_archived AND a.deleted_at IS NULL
                    AND a.currency_code = NEW.currency_code
                    AND a.preset_id = CASE NEW.preset_id WHEN 'YAPE' THEN 'BCP' WHEN 'PLIN' THEN 'BBVA' END
            ) THEN
                RAISE EXCEPTION 'INVALID_WALLET_AFFILIATION: Wallet requires a compatible active bank account';
            END IF;
        END IF;
    END IF;

    RETURN NEW;
END;
$$;

DROP TRIGGER accounts_validate_preset_compatibility ON public.accounts;
CREATE TRIGGER accounts_validate_preset_compatibility
BEFORE INSERT OR UPDATE OF account_type, preset_id, currency_code, linked_account_id, card_last_four ON public.accounts
FOR EACH ROW EXECUTE FUNCTION internal.validate_account_preset_compatibility();

CREATE OR REPLACE FUNCTION internal.account_sync_projection_v1(a public.accounts)
RETURNS jsonb LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT jsonb_build_object('id',a.id,'creation_operation_id',a.creation_operation_id,
   'alias',a.name,'type',a.account_type,'currency',a.currency_code,'preset_id',a.preset_id,
   'card_last_four',a.card_last_four,
   'initial_balance_minor_units',a.initial_balance_minor_units,'opened_at',a.opened_at,
   'is_archived',a.is_archived,'linked_account_id',a.linked_account_id,'color',a.color,'icon',a.icon,
   'effective_opening_balance_minor_units',COALESCE((SELECT sum(m.amount_minor_units)
     FROM public.financial_movements m WHERE m.user_id=a.user_id AND m.account_id=a.id
       AND m.status='POSTED' AND (m.kind='OPENING' OR m.adjusts_movement_id IN
         (SELECT id FROM public.financial_movements WHERE user_id=a.user_id AND opening_account_id=a.id)
         OR m.reverses_movement_id IN (SELECT id FROM public.financial_movements
           WHERE user_id=a.user_id AND account_id=a.id AND kind IN ('OPENING','ADJUSTMENT')))),0),
   'opening_movements',COALESCE((SELECT jsonb_agg(to_jsonb(m) ORDER BY m.created_at,m.operation_sequence,m.id)
     FROM public.financial_movements m WHERE m.user_id=a.user_id AND m.account_id=a.id
       AND (m.kind='OPENING' OR m.adjusts_movement_id IN
         (SELECT id FROM public.financial_movements WHERE user_id=a.user_id AND opening_account_id=a.id)
         OR m.reverses_movement_id IN (SELECT id FROM public.financial_movements
           WHERE user_id=a.user_id AND account_id=a.id AND kind IN ('OPENING','ADJUSTMENT')))), '[]'::jsonb))
$$;

CREATE OR REPLACE FUNCTION private.instrument_quota_groups(p_user_id uuid)
RETURNS TABLE(instrument_id uuid, quota_id uuid)
LANGUAGE sql STABLE SECURITY INVOKER SET search_path = '' AS $groups$
  SELECT a.id, COALESCE(parent.id, a.id)
  FROM public.accounts a
  LEFT JOIN public.accounts parent ON parent.id = a.linked_account_id AND parent.user_id = a.user_id
    AND parent.account_type IN ('SAVINGS','BANK') AND NOT parent.is_archived AND parent.deleted_at IS NULL
  WHERE a.user_id = p_user_id AND NOT a.is_archived AND a.deleted_at IS NULL
    AND a.account_type::text NOT IN ('CASH','GOALS_VIRTUAL','CREDIT_LIABILITY','TRANSPORT_CARD')
  UNION ALL
  SELECT c.id, CASE WHEN NOT c.is_credit THEN COALESCE(parent.id, c.id) ELSE c.id END
  FROM public.cards c
  LEFT JOIN public.accounts parent ON parent.id = c.account_id AND parent.user_id = c.user_id
    AND parent.account_type IN ('SAVINGS','BANK') AND NOT parent.is_archived AND parent.deleted_at IS NULL
  WHERE c.user_id = p_user_id AND NOT c.is_archived AND c.deleted_at IS NULL;
$groups$;

CREATE OR REPLACE FUNCTION public.apply_plan_quota_selection(
    p_contract_version integer, p_operation_id uuid, p_feature_key text, p_selection_revision bigint, p_items jsonb
)
RETURNS TABLE(contract_version smallint, operation_id uuid, result text, feature_key text, accepted_revision text, current_items jsonb, server_time text)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
    uid uuid := private.request_user_id();
    feature text := upper(p_feature_key);
    item jsonb;
    resource uuid;
    kind text;
    allowed integer;
    unique_resources integer;
    expense_resources integer;
    income_resources integer;
    general_resources integer;
    head bigint;
    known private.plan_quota_selection_receipts;
    canonical jsonb;
    hash bytea;
    outcome text;
    stamp timestamptz := clock_timestamp();
BEGIN
    IF uid IS NULL THEN RAISE insufficient_privilege; END IF;
    IF p_contract_version <> 1 OR p_selection_revision < 1 OR p_items IS NULL OR jsonb_typeof(p_items) <> 'array' THEN RAISE data_exception; END IF;
    allowed := CASE feature WHEN 'INSTRUMENTS' THEN 4 WHEN 'CUSTOM_CATEGORIES' THEN 10
        WHEN 'DEBTS' THEN 2 WHEN 'GOALS' THEN 2 WHEN 'BUDGETS' THEN 2 ELSE NULL END;
    IF allowed IS NULL THEN RAISE data_exception USING MESSAGE = 'Unknown quota group'; END IF;
    IF jsonb_array_length(p_items) > allowed THEN RAISE data_exception USING MESSAGE = 'Selection exceeds Free quota'; END IF;

    SELECT COALESCE(jsonb_agg(jsonb_build_object('resource_id', resource_id, 'resource_type', resource_type) ORDER BY resource_id), '[]'::jsonb)
      INTO canonical
      FROM (
        SELECT DISTINCT (value->>'resource_id')::uuid AS resource_id, upper(value->>'resource_type') AS resource_type
        FROM jsonb_array_elements(p_items) AS rows(value)
        WHERE jsonb_typeof(value) = 'object'
          AND (SELECT count(*) FROM jsonb_object_keys(value)) = 2
          AND value ? 'resource_id' AND value ? 'resource_type'
      ) normalized;
    SELECT count(DISTINCT (value->>'resource_id')::uuid) INTO unique_resources
      FROM jsonb_array_elements(p_items) AS rows(value)
     WHERE jsonb_typeof(value) = 'object' AND value ? 'resource_id';
    IF jsonb_array_length(canonical) <> jsonb_array_length(p_items) OR unique_resources <> jsonb_array_length(p_items) THEN
        RAISE data_exception USING MESSAGE = 'Malformed or duplicate selection item';
    END IF;

    FOR item IN SELECT value FROM jsonb_array_elements(canonical) AS rows(value) LOOP
        resource := (item->>'resource_id')::uuid;
        kind := item->>'resource_type';
        IF NOT (
            (feature = 'INSTRUMENTS' AND kind = 'ACCOUNT' AND EXISTS (
                SELECT 1 FROM public.accounts a WHERE a.id = resource AND a.user_id = uid AND a.account_type::text NOT IN ('CASH','GOALS_VIRTUAL','CREDIT_LIABILITY','TRANSPORT_CARD') AND NOT a.is_archived AND a.deleted_at IS NULL
            )) OR
            (feature = 'INSTRUMENTS' AND kind = 'CARD' AND EXISTS (
                SELECT 1 FROM public.cards c WHERE c.id = resource AND c.user_id = uid AND NOT c.is_archived AND c.deleted_at IS NULL
            )) OR
            (feature = 'CUSTOM_CATEGORIES' AND kind = 'CATEGORY_ROOT' AND EXISTS (
                SELECT 1 FROM public.categories c WHERE c.id = resource AND c.user_id = uid AND c.parent_id IS NULL AND c.origin = 'CUSTOM' AND c.is_active AND c.deleted_at IS NULL
            )) OR
            (feature = 'DEBTS' AND kind = 'DEBT' AND EXISTS (
                SELECT 1 FROM public.debts d WHERE d.id = resource AND d.user_id = uid AND d.status = 'ACTIVE' AND d.deleted_at IS NULL
            )) OR
            (feature = 'GOALS' AND kind = 'GOAL' AND EXISTS (
                SELECT 1 FROM public.goals g WHERE g.id = resource AND g.user_id = uid AND g.status = 'ACTIVE' AND g.deleted_at IS NULL
            )) OR
            (feature = 'BUDGETS' AND kind = 'BUDGET' AND EXISTS (
                SELECT 1 FROM public.budgets b WHERE b.id = resource AND b.user_id = uid AND b.is_active AND b.deleted_at IS NULL
            ))
        ) THEN RAISE data_exception USING MESSAGE = 'Selection contains an ineligible resource'; END IF;
    END LOOP;

    IF feature = 'CUSTOM_CATEGORIES' THEN
        SELECT
            count(*) FILTER (WHERE c.category_type::text = 'EXPENSE'),
            count(*) FILTER (WHERE c.category_type::text = 'INCOME'),
            count(*) FILTER (WHERE c.category_type::text = 'GENERAL')
        INTO expense_resources, income_resources, general_resources
        FROM jsonb_array_elements(canonical) AS rows(value)
        JOIN public.categories c ON c.id = (value->>'resource_id')::uuid;

        IF (expense_resources + general_resources) > 5 OR (income_resources + general_resources) > 5 THEN
            RAISE data_exception USING MESSAGE = 'Selection exceeds the five-root Free category limit per type';
        END IF;
    END IF;

    hash := private.plan_quota_selection_hash(p_contract_version, p_operation_id, feature, p_selection_revision, canonical);
    INSERT INTO private.plan_quota_selection_heads(user_id, feature_key) VALUES (uid, feature) ON CONFLICT DO NOTHING;
    SELECT h.accepted_revision INTO head FROM private.plan_quota_selection_heads h WHERE h.user_id = uid AND h.feature_key = feature FOR UPDATE;
    SELECT * INTO known FROM private.plan_quota_selection_receipts r WHERE r.user_id = uid AND r.operation_id = p_operation_id;
    IF known.operation_id IS NOT NULL THEN
        outcome := CASE WHEN known.payload_hash = hash AND known.first_result = 'APPLIED' THEN 'DUPLICATE'
            WHEN known.payload_hash = hash THEN known.first_result ELSE 'CONFLICT' END;
    ELSE
        outcome := CASE WHEN p_selection_revision > head THEN 'APPLIED' ELSE 'STALE' END;
        IF outcome = 'APPLIED' THEN
            DELETE FROM private.plan_quota_selection_items i WHERE i.user_id = uid AND i.feature_key = feature;
            INSERT INTO private.plan_quota_selection_items(user_id, feature_key, resource_id, resource_type, created_at)
            SELECT uid, feature, (value->>'resource_id')::uuid, value->>'resource_type', stamp
            FROM jsonb_array_elements(canonical) AS rows(value);
            UPDATE private.plan_quota_selection_heads h SET accepted_revision = p_selection_revision, updated_at = stamp
             WHERE h.user_id = uid AND h.feature_key = feature;
            head := p_selection_revision;
        END IF;
        INSERT INTO private.plan_quota_selection_receipts(user_id, operation_id, feature_key, contract_version,
            selection_revision, payload_hash, first_result, accepted_revision_at_first_seen, first_seen_at)
        VALUES (uid, p_operation_id, feature, p_contract_version, p_selection_revision, hash, outcome, head, stamp);
    END IF;

    SELECT COALESCE(jsonb_agg(jsonb_build_object('resource_id', i.resource_id, 'resource_type', i.resource_type) ORDER BY i.resource_id), '[]'::jsonb)
      INTO canonical FROM private.plan_quota_selection_items i WHERE i.user_id = uid AND i.feature_key = feature;
    RETURN QUERY SELECT 1::smallint, p_operation_id, outcome, feature, head::text, canonical,
        to_char(stamp AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"');
END;
$function$;

CREATE OR REPLACE FUNCTION private.is_plan_quota_resource_locked(p_user_id uuid, p_feature_key text, p_resource_id uuid)
RETURNS boolean
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
    feature text := upper(p_feature_key);
    target_id uuid := p_resource_id;
    active_count integer;
    allowed integer;
    selected boolean;
    resource_active boolean;
    root_id uuid;
    root_type text;
    root_origin text;
    expense_count integer;
    income_count integer;
    general_count integer;
BEGIN
    IF feature = 'INSTRUMENTS' THEN
        IF private.is_user_pro(p_user_id) THEN RETURN false; END IF;
        SELECT g.quota_id INTO target_id FROM private.instrument_quota_groups(p_user_id) g
        WHERE g.instrument_id = p_resource_id;
        IF target_id IS NULL THEN RETURN false; END IF;
        IF (SELECT count(DISTINCT g.quota_id) FROM private.instrument_quota_groups(p_user_id) g) <= 4 THEN
            RETURN false;
        END IF;
        RETURN NOT EXISTS (
            SELECT 1 FROM private.plan_quota_selection_items i
            JOIN private.instrument_quota_groups(p_user_id) g ON g.instrument_id = i.resource_id
            WHERE i.user_id = p_user_id AND i.feature_key = feature AND g.quota_id = target_id
        );

    ELSIF feature = 'CUSTOM_CATEGORIES' THEN
        SELECT COALESCE(c.parent_id, c.id), root.category_type::text, root.origin::text
        INTO root_id, root_type, root_origin
        FROM public.categories c
        JOIN public.categories root ON root.id = COALESCE(c.parent_id, c.id)
        WHERE c.id = target_id AND (c.user_id = p_user_id OR c.user_id IS NULL);

        IF root_id IS NULL OR root_origin <> 'CUSTOM' THEN RETURN false; END IF;

        SELECT EXISTS (SELECT 1 FROM public.categories c WHERE c.id = root_id AND c.user_id = p_user_id
            AND c.parent_id IS NULL AND c.origin = 'CUSTOM' AND c.is_active AND c.deleted_at IS NULL) INTO resource_active;

        IF NOT resource_active THEN RETURN false; END IF;

        SELECT
            count(*) FILTER (WHERE c.category_type::text = 'EXPENSE'),
            count(*) FILTER (WHERE c.category_type::text = 'INCOME'),
            count(*) FILTER (WHERE c.category_type::text = 'GENERAL')
        INTO expense_count, income_count, general_count
        FROM public.categories c
        WHERE c.user_id = p_user_id AND c.parent_id IS NULL AND c.origin = 'CUSTOM'
          AND c.is_active AND c.deleted_at IS NULL;

        target_id := root_id;
        IF root_type = 'EXPENSE' THEN
            IF (expense_count + general_count) <= 5 THEN RETURN false; END IF;
        ELSIF root_type = 'INCOME' THEN
            IF (income_count + general_count) <= 5 THEN RETURN false; END IF;
        ELSIF root_type = 'GENERAL' THEN
            IF (expense_count + general_count) <= 5 AND (income_count + general_count) <= 5 THEN RETURN false; END IF;
        ELSE
            RETURN false;
        END IF;

        SELECT EXISTS (
            SELECT 1 FROM private.plan_quota_selection_items i
            WHERE i.user_id = p_user_id AND i.feature_key = feature AND i.resource_id = target_id
        ) INTO selected;
        RETURN NOT selected;
    ELSE
        RETURN false;
    END IF;
END;
$function$;

CREATE OR REPLACE FUNCTION public.create_account_v1(p_command jsonb)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
    v_user_id uuid;
    v_operation_id uuid;
    v_account_id uuid;
    v_opening_movement_id uuid;
    v_alias text;
    v_type public.account_type;
    v_currency bpchar(3);
    v_preset_id text;
    v_card_last_four text;
    v_color text;
    v_icon text;
    v_linked_account_id uuid;
    v_required_preset text;
    v_initial_balance bigint;
    v_opened_at timestamptz;
    v_request_hash text;
    v_existing_receipt record;
    v_computable_count integer;
    v_response jsonb;
BEGIN
    v_user_id := auth.uid();
    IF v_user_id IS NULL THEN RAISE EXCEPTION 'UNAUTHORIZED: Authentication required'; END IF;
    PERFORM pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended('instrument-quota:' || v_user_id::text, 0));
    v_operation_id := (p_command->>'operation_id')::uuid;
    v_account_id := (p_command->>'account_id')::uuid;
    v_opening_movement_id := (p_command->>'opening_movement_id')::uuid;
    v_alias := trim(p_command->>'alias');
    v_type := (p_command->>'type')::public.account_type;
    v_currency := (p_command->>'currency')::bpchar(3);
    v_preset_id := p_command->>'preset_id';
    v_card_last_four := p_command->>'card_last_four';
    v_color := p_command->>'color';
    v_icon := p_command->>'icon';
    v_initial_balance := (p_command->>'initial_balance_minor_units')::bigint;
    v_opened_at := (p_command->>'opened_at')::timestamptz;
    v_request_hash := p_command->>'payload_hash';
    v_linked_account_id := NULLIF(p_command->>'linked_account_id', '')::uuid;

    IF v_operation_id IS NULL OR v_account_id IS NULL OR v_opening_movement_id IS NULL THEN
        RAISE EXCEPTION 'INVALID_REQUEST: Missing required UUIDs';
    END IF;
    IF v_initial_balance < 0 THEN RAISE EXCEPTION 'INVALID_AMOUNT: Initial balance cannot be negative'; END IF;
    SELECT * INTO v_existing_receipt FROM internal.command_receipts
    WHERE user_id = v_user_id AND idempotency_key = v_operation_id::text;
    IF FOUND THEN
        IF v_existing_receipt.request_hash = v_request_hash THEN RETURN v_existing_receipt.response_payload; END IF;
        RAISE EXCEPTION 'OPERATION_COLLISION: Operation ID reused with differing payload';
    END IF;

    IF v_linked_account_id IS NOT NULL THEN
        v_required_preset := CASE v_preset_id WHEN 'YAPE' THEN 'BCP' WHEN 'PLIN' THEN 'BBVA' ELSE NULL END;
        IF v_type <> 'WALLET' OR v_required_preset IS NULL OR v_initial_balance <> 0 OR NOT EXISTS (
            SELECT 1 FROM public.accounts a
            WHERE a.id = v_linked_account_id AND a.user_id = v_user_id
              AND a.account_type IN ('SAVINGS', 'BANK') AND NOT a.is_archived
              AND a.currency_code = v_currency AND a.preset_id = v_required_preset
        ) THEN
            RAISE EXCEPTION 'INVALID_WALLET_AFFILIATION: Wallet requires a compatible active bank account and zero own balance';
        END IF;
    END IF;

    IF v_type NOT IN ('CASH', 'TRANSPORT_CARD') AND v_linked_account_id IS NULL THEN
        SELECT count(DISTINCT quota_id) INTO v_computable_count FROM private.instrument_quota_groups(v_user_id);
        IF private.is_instrument_quota_blocked(v_user_id, v_computable_count) THEN RAISE EXCEPTION 'FREE_LIMIT_REACHED: Maximum 4 active instruments reached under Free tier'; END IF;
    END IF;

    INSERT INTO public.accounts (
        id, user_id, creation_operation_id, name, account_type, currency_code,
        institution_code, color_argb, icon_key, initial_balance_minor_units, opened_at,
        preset_id, color, icon, is_archived, revision, linked_account_id, card_last_four
    ) VALUES (
        v_account_id, v_user_id, v_operation_id, v_alias, v_type, v_currency,
        v_preset_id, NULL, v_icon, v_initial_balance, v_opened_at,
        v_preset_id, v_color, v_icon, false, 1, v_linked_account_id, v_card_last_four
    );

    INSERT INTO public.financial_movements (
        id, operation_id, operation_sequence, user_id, kind, amount_minor_units,
        currency, account_id, opening_account_id, effective_at, status
    ) VALUES (
        v_opening_movement_id, v_operation_id, 0, v_user_id, 'OPENING', v_initial_balance,
        v_currency, v_account_id, v_account_id, v_opened_at, 'POSTED'
    );

    INSERT INTO internal.sync_changes(user_id, entity_type, entity_id, revision, operation, payload)
    VALUES (v_user_id, 'ACCOUNT', v_account_id, 1, 'UPSERT', jsonb_build_object(
        'id', v_account_id, 'creation_operation_id', v_operation_id, 'alias', v_alias,
        'type', v_type, 'currency', v_currency, 'preset_id', v_preset_id,
        'initial_balance_minor_units', v_initial_balance,
        'opened_at', v_opened_at, 'linked_account_id', v_linked_account_id,
        'card_last_four', v_card_last_four
    ));
    v_response := jsonb_build_object('status', 'APPLIED', 'account_id', v_account_id,
        'opening_movement_id', v_opening_movement_id, 'revision', 1);
    INSERT INTO internal.command_receipts(user_id, idempotency_key, command_type, request_hash, response_payload, status)
    VALUES (v_user_id, v_operation_id::text, 'CREATE_ACCOUNT', v_request_hash, v_response, 'APPLIED');
    RETURN v_response;
END;
$$;

CREATE OR REPLACE FUNCTION public.update_instrument_appearance_v1(p_command jsonb)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
 owner_id uuid := auth.uid();
 target_id uuid := (p_command->>'instrument_id')::uuid;
 kind text := p_command->>'instrument_type';
 label text := btrim(COALESCE(p_command->>'alias',p_command->>'name'));
 operation_id text := p_command->>'operation_id';
 command_hash text := encode(extensions.digest(p_command::text,'sha256'),'hex');
 prior record;
 new_revision bigint;
 response jsonb;
BEGIN
 IF owner_id IS NULL THEN RAISE EXCEPTION 'UNAUTHORIZED'; END IF;
 IF operation_id IS NULL OR label IS NULL OR length(label) NOT BETWEEN 1 AND 120 THEN
   RAISE EXCEPTION 'INVALID_APPEARANCE';
 END IF;
 PERFORM pg_advisory_xact_lock(hashtextextended(owner_id::text||':'||operation_id,0));
 SELECT request_hash,response_payload INTO prior FROM internal.command_receipts
 WHERE user_id=owner_id AND idempotency_key=operation_id;
 IF FOUND THEN
   IF prior.request_hash<>command_hash THEN RAISE EXCEPTION 'IDEMPOTENCY_CONFLICT'; END IF;
   RETURN jsonb_set(prior.response_payload,'{status}','"DUPLICATE"'::jsonb);
 END IF;
 IF kind='ACCOUNT' THEN
   UPDATE public.accounts SET name=label,color=p_command->>'color',icon=p_command->>'icon',
     preset_id=COALESCE(p_command->>'preset_id',preset_id),
     card_last_four=CASE
       WHEN p_command ? 'card_last_four' THEN p_command->>'card_last_four'
       WHEN COALESCE(p_command->>'preset_id',preset_id) IS NOT DISTINCT FROM preset_id THEN card_last_four
       ELSE NULL
     END,
     revision=revision+1,updated_at=now()
   WHERE id=target_id AND user_id=owner_id
     AND revision=COALESCE((p_command->>'expected_revision')::bigint,revision)
   RETURNING revision INTO new_revision;
 ELSIF kind='CARD' THEN
   UPDATE public.cards SET alias=label,color=p_command->>'color',icon=p_command->>'icon',
     preset_id=COALESCE(p_command->>'preset_id',preset_id),revision=revision+1,updated_at=now()
   WHERE id=target_id AND user_id=owner_id
     AND revision=COALESCE((p_command->>'expected_revision')::bigint,revision)
   RETURNING revision INTO new_revision;
 ELSE RAISE EXCEPTION 'INVALID_INSTRUMENT_TYPE';
 END IF;
 IF new_revision IS NULL THEN RAISE EXCEPTION 'NOT_FOUND_OR_REVISION_CONFLICT'; END IF;
 response:=jsonb_build_object('status','APPLIED','instrument_id',target_id,
   'account_id',CASE WHEN kind='ACCOUNT' THEN target_id END,
   'card_id',CASE WHEN kind='CARD' THEN target_id END,'revision',new_revision);
 INSERT INTO internal.command_receipts(id,user_id,idempotency_key,command_type,request_hash,response_payload,status)
 VALUES(extensions.gen_random_uuid(),owner_id,operation_id,'UPDATE_APPEARANCE',command_hash,response,'APPLIED');
 RETURN response;
END;
$$;

CREATE OR REPLACE FUNCTION public.set_instrument_archived_v1(p_command jsonb)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
    v_user_id uuid;
    v_operation_id uuid;
    v_instrument_id uuid;
    v_instrument_type text;
    v_is_archived boolean;
    v_current_revision bigint;
    v_account_type public.account_type;
    v_response jsonb;
    v_hash text;
    v_receipt internal.command_receipts%ROWTYPE;
BEGIN
    v_user_id := auth.uid();
    IF v_user_id IS NULL THEN
        RAISE EXCEPTION 'UNAUTHORIZED: Authentication required';
    END IF;

    v_operation_id := (p_command->>'operation_id')::uuid;
    v_instrument_id := (p_command->>'instrument_id')::uuid;
    v_instrument_type := p_command->>'instrument_type';
    v_is_archived := (p_command->>'is_archived')::boolean;

    IF v_operation_id IS NULL THEN RAISE EXCEPTION 'INVALID_REQUEST: operation_id is required'; END IF;
    PERFORM pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended(v_user_id::text || ':' || v_operation_id::text, 0));
    v_hash := pg_catalog.encode(extensions.digest(pg_catalog.convert_to((p_command - 'payload_hash')::text, 'UTF8'), 'sha256'), 'hex');
    SELECT * INTO v_receipt FROM internal.command_receipts
      WHERE user_id=v_user_id AND idempotency_key=v_operation_id::text;
    IF FOUND THEN
        IF v_receipt.command_type <> 'SET_ARCHIVED' OR v_receipt.request_hash <> v_hash THEN
            RAISE EXCEPTION 'OPERATION_COLLISION: differing archive request';
        END IF;
        RETURN v_receipt.response_payload;
    END IF;

    PERFORM pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended('instrument-quota:' || v_user_id::text, 0));

    IF v_instrument_type = 'ACCOUNT' THEN
        UPDATE public.accounts
        SET is_archived = v_is_archived, revision = revision + 1, updated_at = now()
        WHERE id = v_instrument_id AND user_id = v_user_id
        RETURNING revision, account_type INTO v_current_revision, v_account_type;
    ELSIF v_instrument_type = 'CARD' THEN
        PERFORM 1 FROM public.cards WHERE id = v_instrument_id AND user_id = v_user_id FOR UPDATE;
        IF v_is_archived AND EXISTS (
            SELECT 1 FROM public.cards c WHERE c.id = v_instrument_id AND c.user_id = v_user_id AND c.is_credit
              AND EXISTS (SELECT 1 FROM private.credit_installment_balances(v_user_id, v_instrument_id, NULL) b WHERE b.outstanding_minor > 0)
        ) THEN
            RAISE EXCEPTION 'CARD_HAS_OUTSTANDING_DEBT: Debes liquidar la deuda de la tarjeta antes de archivarla.';
        END IF;
        UPDATE public.cards
        SET is_archived = v_is_archived, revision = revision + 1, updated_at = now()
        WHERE id = v_instrument_id AND user_id = v_user_id
        RETURNING revision INTO v_current_revision;
    ELSE
        RAISE EXCEPTION 'INVALID_REQUEST: Unknown instrument type %', v_instrument_type;
    END IF;

    -- Check the resulting groups; bank/debit/wallet affiliations share one slot.
    -- An exception rolls back the update and every trigger effect atomically.
    IF NOT v_is_archived AND v_account_type IS DISTINCT FROM 'TRANSPORT_CARD' AND NOT private.is_user_pro(v_user_id)
      AND (SELECT count(DISTINCT quota_id) FROM private.instrument_quota_groups(v_user_id)) > 4 THEN
        RAISE EXCEPTION 'FREE_LIMIT_REACHED: Reactivation would exceed Free tier limit of 4 active instruments';
    END IF;

    v_response := jsonb_build_object(
        'status', 'APPLIED',
        'instrument_id', v_instrument_id,
        'is_archived', v_is_archived,
        'revision', v_current_revision
    );

    INSERT INTO internal.command_receipts(user_id,idempotency_key,command_type,request_hash,response_payload,status)
    VALUES(v_user_id,v_operation_id::text,'SET_ARCHIVED',v_hash,v_response,'APPLIED');
    RETURN v_response;
END;
$$;

CREATE OR REPLACE FUNCTION public.register_card_v1(p_command jsonb)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
    v_user_id uuid;
    v_operation_id uuid;
    v_card_id uuid;
    v_account_id uuid;
    v_alias text;
    v_type text;
    v_currency bpchar(3);
    v_network text;
    v_issuer text;
    v_last_four text;
    v_credit_limit bigint;
    v_billing_day integer;
    v_due_day integer;
    v_preset_id text;
    v_style_preset_id text;
    v_color text;
    v_icon text;
    v_request_hash text;
    v_client_request_hash text;
    v_existing_receipt record;
    v_computable_count integer;
    v_linked_account record;
    v_expected_liability_account_id uuid;
    v_response jsonb;
    v_closing_inclusive boolean := coalesce((p_command->>'closing_day_inclusive')::boolean,false);
    v_cycle_basis text := coalesce(p_command->>'cycle_date_basis','OPERATION');
BEGIN
    v_user_id := auth.uid();
    IF v_user_id IS NULL THEN RAISE EXCEPTION 'UNAUTHORIZED: Authentication required'; END IF;
    v_operation_id := (p_command->>'operation_id')::uuid;
    v_card_id := (p_command->>'card_id')::uuid;
    v_account_id := NULLIF(p_command->>'account_id', '')::uuid;
    v_alias := NULLIF(trim(p_command->>'alias'), '');
    IF v_cycle_basis NOT IN ('OPERATION','PROCESSING') THEN RAISE EXCEPTION 'INVALID_REQUEST: Invalid cycle basis'; END IF;
    v_type := upper(p_command->>'type');
    v_currency := NULLIF(trim(p_command->>'currency'), '')::bpchar(3);
    v_network := upper(p_command->>'network');
    v_issuer := NULLIF(trim(p_command->>'issuer'), '');
    v_last_four := trim(p_command->>'last_four_digits');
    v_credit_limit := (p_command->>'credit_limit_minor_units')::bigint;
    v_billing_day := (p_command->>'billing_day')::integer;
    v_due_day := (p_command->>'due_day')::integer;
    v_preset_id := p_command->>'preset_id';
    v_style_preset_id := p_command->>'style_preset_id';
    v_color := p_command->>'color';
    v_icon := p_command->>'icon';
    v_client_request_hash := p_command->>'payload_hash';

    IF v_card_id IS NULL OR v_operation_id IS NULL OR v_client_request_hash IS NULL
       OR v_issuer IS NULL OR length(v_issuer) > 80 OR v_alias IS NOT NULL AND length(v_alias) > 80
       OR v_currency IS NULL OR length(v_last_four) <> 4
       OR v_last_four !~ '^[0-9]{4}$' THEN
        RAISE EXCEPTION 'INVALID_REQUEST: Required card fields are missing or invalid';
    END IF;

    -- Serialize duplicate submissions and compute the receipt identity from
    -- the complete normalized request, never from the client-provided digest.
    PERFORM pg_catalog.pg_advisory_xact_lock(
        pg_catalog.hashtextextended(v_user_id::text || ':' || v_operation_id::text, 0)
    );
    PERFORM pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended('instrument-quota:' || v_user_id::text, 0));
    v_request_hash := pg_catalog.encode(
        extensions.digest(convert_to((p_command - 'payload_hash')::text, 'UTF8'), 'sha256'),
        'hex'
    );

    SELECT * INTO v_existing_receipt FROM internal.command_receipts
    WHERE user_id = v_user_id AND idempotency_key = v_operation_id::text;
    IF FOUND THEN
        -- Accept the previous client-hash format for in-flight commands created
        -- before this migration; all new receipts store the server hash above.
        IF v_existing_receipt.request_hash IN (v_request_hash, v_client_request_hash) THEN
            RETURN v_existing_receipt.response_payload;
        END IF;
        RAISE EXCEPTION 'OPERATION_COLLISION: Operation ID reused with differing payload';
    END IF;

    SELECT count(DISTINCT quota_id) INTO v_computable_count FROM private.instrument_quota_groups(v_user_id);
    IF v_type <> 'DEBIT' AND private.is_instrument_quota_blocked(v_user_id, v_computable_count) THEN
        RAISE EXCEPTION 'FREE_LIMIT_REACHED: Maximum 4 active instruments reached under Free tier';
    END IF;

    IF v_type = 'DEBIT' THEN
        IF v_account_id IS NULL THEN RAISE EXCEPTION 'INVALID_REQUEST: Debit card requires linked account_id'; END IF;
        SELECT * INTO v_linked_account FROM public.accounts
        WHERE id = v_account_id AND user_id = v_user_id AND is_archived = false;
        IF NOT FOUND THEN RAISE EXCEPTION 'ACCOUNT_NOT_FOUND: Linked account must exist and be active'; END IF;
        IF v_linked_account.account_type IN ('CREDIT_LIABILITY', 'TRANSPORT_CARD') THEN
            RAISE EXCEPTION 'INVALID_REQUEST: Debit card cannot link to a liability or transport account';
        END IF;
        v_currency := v_linked_account.currency_code;
    ELSIF v_type = 'CREDIT' THEN
        v_expected_liability_account_id := internal.credit_liability_identity_v1('account', v_user_id, v_card_id);
        IF v_account_id IS DISTINCT FROM v_expected_liability_account_id
           OR v_credit_limit IS NULL OR v_credit_limit < 0
           OR v_billing_day IS NULL OR v_billing_day NOT BETWEEN 1 AND 31
           OR v_due_day IS NULL OR v_due_day NOT BETWEEN 1 AND 31 THEN
            RAISE EXCEPTION 'INVALID_REQUEST: Credit card fields are invalid';
        END IF;
        SELECT * INTO v_linked_account FROM public.accounts
        WHERE id = v_account_id AND user_id = v_user_id;
        IF FOUND THEN
            IF v_linked_account.account_type <> 'CREDIT_LIABILITY'
               OR v_linked_account.currency_code <> v_currency OR v_linked_account.is_archived THEN
                RAISE EXCEPTION 'INVALID_REQUEST: Credit card liability account is incompatible';
            END IF;
        ELSE
            INSERT INTO public.accounts (
                id, user_id, creation_operation_id, name, account_type, currency_code,
                initial_balance_minor_units, opened_at, is_archived, revision
            ) VALUES (
                v_account_id, v_user_id,
                internal.credit_liability_identity_v1('create-operation', v_user_id, v_card_id),
                'Pasivo tarjeta •••• ' || v_last_four, 'CREDIT_LIABILITY', v_currency,
                0, clock_timestamp(), false, 1
            );
        END IF;
    ELSE
        RAISE EXCEPTION 'INVALID_REQUEST: Unknown card type %', v_type;
    END IF;
    IF v_currency NOT IN ('PEN', 'USD') OR NOT EXISTS (SELECT 1 FROM public.currencies WHERE code = v_currency) THEN
        RAISE EXCEPTION 'INVALID_REQUEST: Unsupported card currency';
    END IF;

    INSERT INTO public.cards (
        id, user_id, creation_operation_id, account_id, network, alias, last4,
        is_credit, credit_limit_minor, closing_day, due_day, closing_day_inclusive, cycle_date_basis, currency_code, issuer,
        preset_id, style_preset_id, color, icon, is_archived, revision
    ) VALUES (
        v_card_id, v_user_id, v_operation_id, v_account_id, v_network,
        COALESCE(v_alias, v_issuer), v_last_four, (v_type = 'CREDIT'), v_credit_limit,
        v_billing_day, v_due_day, v_closing_inclusive, v_cycle_basis, v_currency, v_issuer, v_preset_id,
        v_style_preset_id, v_color, v_icon, false, 1
    );

    IF v_type = 'CREDIT' THEN
        INSERT INTO internal.sync_changes(user_id, entity_type, entity_id, revision, operation, payload)
        SELECT a.user_id, 'ACCOUNT', a.id, a.revision, 'UPSERT', jsonb_build_object(
            'id', a.id, 'creation_operation_id', a.creation_operation_id,
            'alias', a.name, 'type', a.account_type, 'currency', a.currency_code,
            'initial_balance_minor_units', a.initial_balance_minor_units,
            'opened_at', a.opened_at, 'is_archived', a.is_archived
        )
        FROM public.accounts a WHERE a.id = v_account_id AND a.user_id = v_user_id
          AND NOT EXISTS (
              SELECT 1 FROM internal.sync_changes sc
              WHERE sc.user_id = v_user_id AND sc.entity_type = 'ACCOUNT' AND sc.entity_id = v_account_id
          );
    END IF;

    INSERT INTO internal.sync_changes(user_id, entity_type, entity_id, revision, operation, payload)
    SELECT v_user_id, 'CARD', c.id, c.revision, 'UPSERT', internal.card_sync_projection_v1(c)
    FROM public.cards c WHERE c.id = v_card_id AND c.user_id = v_user_id;

    v_response := jsonb_build_object('status', 'APPLIED', 'card_id', v_card_id, 'revision', 1);
    INSERT INTO internal.command_receipts(user_id, idempotency_key, command_type, request_hash, response_payload, status)
    VALUES (v_user_id, v_operation_id::text, 'REGISTER_CARD', v_request_hash, v_response, 'APPLIED');
    RETURN v_response;
END;
$$;

-- Ordinary income (including salary) cannot credit a transit card.
-- Reimbursements still use the original expense account.
CREATE FUNCTION internal.validate_transport_income_destination()
RETURNS trigger LANGUAGE plpgsql SET search_path = '' AS $$
BEGIN
    IF NEW.transaction_type = 'INCOME' AND NEW.operation_kind = 'STANDARD' AND EXISTS (
        SELECT 1 FROM public.accounts a
        WHERE a.id = NEW.account_id AND a.user_id = NEW.user_id AND a.account_type = 'TRANSPORT_CARD'
    ) THEN
        RAISE EXCEPTION 'INVALID_REQUEST: A transport card cannot receive ordinary income';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER transactions_validate_transport_income_destination
BEFORE INSERT OR UPDATE OF transaction_type, operation_kind, account_id ON public.transactions
FOR EACH ROW EXECUTE FUNCTION internal.validate_transport_income_destination();
REVOKE ALL ON FUNCTION internal.validate_transport_income_destination() FROM PUBLIC, anon, authenticated, service_role;

NOTIFY pgrst, 'reload schema';
COMMIT;
