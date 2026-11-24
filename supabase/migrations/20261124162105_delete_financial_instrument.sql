BEGIN;

-- accounts and cards already have nullable deleted_at columns in the financial baseline.
CREATE OR REPLACE FUNCTION internal.account_sync_projection_v1(a public.accounts)
RETURNS jsonb LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT jsonb_build_object('id',a.id,'creation_operation_id',a.creation_operation_id,
   'alias',a.name,'type',a.account_type,'currency',a.currency_code,'preset_id',a.preset_id,
   'card_last_four',a.card_last_four,
   'initial_balance_minor_units',a.initial_balance_minor_units,'opened_at',a.opened_at,
   'is_archived',a.is_archived,'deleted_at',a.deleted_at,'linked_account_id',a.linked_account_id,'color',a.color,'icon',a.icon,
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

CREATE OR REPLACE FUNCTION internal.card_sync_projection_v1(p_card public.cards)
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
    SELECT jsonb_build_object(
        'id', p_card.id,
        'creation_operation_id', p_card.creation_operation_id,
        'account_id', p_card.account_id,
        'alias', NULLIF(btrim(p_card.alias), ''),
        'type', CASE WHEN p_card.is_credit THEN 'CREDIT' ELSE 'DEBIT' END,
        'currency', NULLIF(btrim(p_card.currency_code::text), ''),
        'network', COALESCE(NULLIF(btrim(p_card.network), ''), 'OTHER'),
        'issuer', COALESCE(NULLIF(btrim(p_card.issuer), ''), 'Desconocido'),
        'last_four_digits', btrim(p_card.last4::text),
        'credit_limit_minor_units', p_card.credit_limit_minor,
        'billing_day', p_card.closing_day,
        'due_day', p_card.due_day,
        'closing_day_inclusive',p_card.closing_day_inclusive, 'cycle_date_basis',p_card.cycle_date_basis,
        'preset_id', p_card.preset_id,
        'style_preset_id', p_card.style_preset_id,
        'color', p_card.color,
        'icon', p_card.icon,
        'is_archived', p_card.is_archived,
        'deleted_at', p_card.deleted_at,
        'personal_tea_bps', p_card.personal_tea_bps,
        'created_at', p_card.created_at
    )
$$;

CREATE OR REPLACE FUNCTION public.pull_financial_changes_v1(
    contract_version integer DEFAULT 1, after_sequence bigint DEFAULT 0, "limit" integer DEFAULT 100
) RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE v_owner uuid:=auth.uid(); v_result jsonb; v_changes jsonb;
BEGIN
    IF v_owner IS NULL THEN RAISE EXCEPTION 'UNAUTHORIZED: Authentication required'; END IF;
    v_result:=internal.pull_financial_changes_pre_credit_terms_v1(contract_version,after_sequence,"limit");
    SELECT coalesce(jsonb_agg(
        CASE WHEN item->>'entity_type'='TRANSACTION' AND item->>'operation'='UPSERT'
             AND t.id IS NOT NULL
        THEN jsonb_set(jsonb_set(item,'{payload}',internal.transaction_sync_projection_v1(t)),
            '{revision}',to_jsonb(t.revision))
        WHEN item->>'entity_type'='CARD' AND c.deleted_at IS NOT NULL
        THEN item || jsonb_build_object('operation','UPSERT','revision',c.revision,
          'payload',internal.card_sync_projection_v1(c))
        WHEN item->>'entity_type'='ACCOUNT' AND item->>'operation'='UPSERT' AND a.id IS NOT NULL
        THEN jsonb_set(jsonb_set(item,'{payload}',internal.account_sync_projection_v1(a)),
          '{revision}',to_jsonb(a.revision)) ELSE item END ORDER BY ordinal), '[]'::jsonb)
    INTO v_changes
    FROM jsonb_array_elements(coalesce(v_result->'changes','[]'::jsonb)) WITH ORDINALITY changes(item,ordinal)
    LEFT JOIN public.transactions t ON t.user_id=v_owner AND t.id=(item->>'entity_id')::uuid
    LEFT JOIN public.cards c ON c.user_id=v_owner AND c.id=(item->>'entity_id')::uuid
    LEFT JOIN public.accounts a ON a.user_id=v_owner AND a.id=(item->>'entity_id')::uuid;
    RETURN v_result || jsonb_build_object('changes',v_changes);
END $$;

CREATE FUNCTION private.prevent_deleted_instrument_reactivation()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
    IF OLD.deleted_at IS NOT NULL AND (NEW.deleted_at IS NULL OR NOT NEW.is_archived) THEN
        RAISE EXCEPTION 'INSTRUMENT_ALREADY_DELETED';
    END IF;
    IF TG_TABLE_NAME = 'accounts' AND OLD.is_archived AND NOT NEW.is_archived THEN
        IF EXISTS (
            SELECT 1 FROM public.accounts a
            WHERE a.id=NEW.linked_account_id AND a.user_id=NEW.user_id AND a.deleted_at IS NOT NULL
        ) THEN
            RAISE EXCEPTION 'AFFILIATED_ACCOUNT_DELETED';
        END IF;
    END IF;
    RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION private.prevent_deleted_instrument_reactivation() FROM PUBLIC, anon, authenticated;

CREATE TRIGGER accounts_prevent_deleted_reactivation
BEFORE UPDATE OF is_archived, deleted_at ON public.accounts
FOR EACH ROW EXECUTE FUNCTION private.prevent_deleted_instrument_reactivation();

CREATE TRIGGER cards_prevent_deleted_reactivation
BEFORE UPDATE OF is_archived, deleted_at ON public.cards
FOR EACH ROW EXECUTE FUNCTION private.prevent_deleted_instrument_reactivation();

CREATE FUNCTION private.instrument_has_history_v1(p_owner uuid, p_id uuid, p_type text, p_excluded_card uuid)
RETURNS boolean
LANGUAGE sql STABLE
SET search_path = ''
AS $$
    WITH registration_opening AS (
        SELECT m.id
        FROM public.financial_movements m
        JOIN public.accounts a ON a.id=m.account_id AND a.user_id=m.user_id
          AND a.creation_operation_id=m.operation_id
        WHERE p_type='ACCOUNT' AND m.user_id=p_owner AND m.account_id=p_id
          AND m.opening_account_id=p_id AND m.kind='OPENING' AND m.operation_sequence=0
    )
    SELECT EXISTS (
        SELECT 1 FROM public.transactions t WHERE t.user_id=p_owner
            AND ((p_type='ACCOUNT' AND t.account_id=p_id) OR (p_type='CARD' AND t.card_id=p_id))
        UNION ALL
        SELECT 1 FROM public.financial_movements m WHERE m.user_id=p_owner
            AND ((p_type='ACCOUNT' AND (m.account_id=p_id OR m.opening_account_id=p_id))
                 OR (p_type='CARD' AND m.card_id=p_id))
            AND m.id NOT IN (SELECT id FROM registration_opening)
        UNION ALL
        SELECT 1 FROM internal.ledger_entries le WHERE p_type='ACCOUNT' AND le.user_id=p_owner
            AND le.account_id=p_id AND NOT EXISTS (
                SELECT 1 FROM registration_opening o WHERE o.id=le.financial_movement_id
            )
        UNION ALL
        SELECT 1 FROM public.accounts a WHERE p_type='ACCOUNT' AND a.user_id=p_owner AND a.linked_account_id=p_id
        UNION ALL
        SELECT 1 FROM public.cards c WHERE p_type='ACCOUNT' AND c.user_id=p_owner AND c.account_id=p_id
            AND c.id IS DISTINCT FROM p_excluded_card
        UNION ALL
        SELECT 1 FROM public.goals g WHERE p_type='ACCOUNT' AND g.user_id=p_owner AND g.linked_account_id=p_id
        UNION ALL
        SELECT 1 FROM public.goal_events e WHERE p_type='ACCOUNT' AND e.user_id=p_owner AND e.backing_account_id=p_id
        UNION ALL
        SELECT 1 FROM public.card_personal_teas tea WHERE p_type='CARD' AND tea.user_id=p_owner AND tea.card_id=p_id::text
        UNION ALL
        SELECT 1 FROM public.recurrences r WHERE r.user_id=p_owner
            AND r.template_transaction::text LIKE '%"' || p_id::text || '"%'
        UNION ALL
        SELECT 1 FROM public.transaction_revisions r WHERE r.user_id=p_owner
            AND (r.previous_payload::text LIKE '%"' || p_id::text || '"%'
              OR r.new_payload::text LIKE '%"' || p_id::text || '"%')
    );
$$;
REVOKE ALL ON FUNCTION private.instrument_has_history_v1(uuid,uuid,text,uuid) FROM PUBLIC, anon, authenticated;

CREATE FUNCTION private.delete_opening_only_account_v1(p_account public.accounts)
RETURNS void
LANGUAGE plpgsql
SET search_path = ''
AS $$
BEGIN
    DELETE FROM internal.ledger_entries le USING public.financial_movements m
    WHERE le.user_id=p_account.user_id AND le.account_id=p_account.id AND le.financial_movement_id=m.id
      AND m.user_id=p_account.user_id AND m.account_id=p_account.id AND m.opening_account_id=p_account.id
      AND m.kind='OPENING' AND m.operation_id=p_account.creation_operation_id AND m.operation_sequence=0;

    DELETE FROM public.accounts WHERE id=p_account.id AND user_id=p_account.user_id;
    INSERT INTO internal.sync_changes(user_id,entity_type,entity_id,revision,operation,payload)
    VALUES(p_account.user_id,'ACCOUNT',p_account.id,p_account.revision+1,'DELETE',jsonb_build_object('id',p_account.id));
END;
$$;
REVOKE ALL ON FUNCTION private.delete_opening_only_account_v1(public.accounts) FROM PUBLIC, anon, authenticated;

CREATE FUNCTION public.delete_financial_instrument_v1(p_command jsonb)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
    v_user_id uuid := auth.uid();
    v_operation_id uuid := (p_command->>'operation_id')::uuid;
    v_id uuid := (p_command->>'instrument_id')::uuid;
    v_type text := p_command->>'instrument_type';
    v_hash text;
    v_receipt internal.command_receipts%ROWTYPE;
    v_account public.accounts%ROWTYPE;
    v_card public.cards%ROWTYPE;
    v_keep boolean := COALESCE((p_command->>'keep_history')::boolean, false);
    v_physical_only boolean := COALESCE((p_command->>'physical_only')::boolean, false);
    v_outcome text;
    v_revision bigint;
    v_response jsonb;
BEGIN
    IF v_user_id IS NULL THEN RAISE EXCEPTION 'UNAUTHORIZED: Authentication required'; END IF;
    IF v_operation_id IS NULL OR v_id IS NULL OR v_type IS NULL OR v_type NOT IN ('ACCOUNT','CARD') THEN
        RAISE EXCEPTION 'INVALID_REQUEST: Invalid instrument or operation ID';
    END IF;

    PERFORM pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended(v_user_id::text || ':' || v_operation_id::text,0));
    v_hash := pg_catalog.encode(extensions.digest(pg_catalog.convert_to((p_command - 'payload_hash')::text,'UTF8'),'sha256'),'hex');
    SELECT * INTO v_receipt FROM internal.command_receipts
    WHERE user_id=v_user_id AND idempotency_key=v_operation_id::text;
    IF FOUND THEN
        IF v_receipt.command_type <> 'DELETE_INSTRUMENT' OR v_receipt.request_hash <> v_hash THEN
            RAISE EXCEPTION 'OPERATION_COLLISION: differing deletion request';
        END IF;
        RETURN v_receipt.response_payload;
    END IF;

    PERFORM pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended('instrument-quota:' || v_user_id::text,0));
    IF v_type='CARD' THEN
        SELECT * INTO v_card FROM public.cards WHERE id=v_id AND user_id=v_user_id FOR UPDATE;
        IF NOT FOUND THEN RETURN jsonb_build_object('status','REJECTED','error','INSTRUMENT_NOT_FOUND'); END IF;
        IF v_card.is_credit AND EXISTS (
            SELECT 1 FROM private.credit_installment_balances(v_user_id,v_id,NULL) b WHERE b.outstanding_minor>0
        ) THEN
            RETURN jsonb_build_object('status','REJECTED','error','CARD_HAS_OUTSTANDING_DEBT');
        END IF;
        IF v_card.is_credit THEN
            SELECT * INTO v_account FROM public.accounts WHERE id=v_card.account_id AND user_id=v_user_id
                AND account_type='CREDIT_LIABILITY' FOR UPDATE;
        END IF;
    ELSE
        SELECT * INTO v_account FROM public.accounts WHERE id=v_id AND user_id=v_user_id FOR UPDATE;
        IF NOT FOUND THEN RETURN jsonb_build_object('status','REJECTED','error','INSTRUMENT_NOT_FOUND'); END IF;
        IF v_account.account_type IN ('CREDIT_LIABILITY','GOALS_VIRTUAL') THEN
            RETURN jsonb_build_object('status','REJECTED','error','INSTRUMENT_NOT_DELETABLE');
        END IF;
        IF EXISTS (
            SELECT 1 FROM public.accounts a WHERE a.user_id=v_user_id AND a.linked_account_id=v_id
              AND a.account_type::text IN ('WALLET','DIGITAL_WALLET') AND NOT a.is_archived AND a.deleted_at IS NULL
        ) THEN
            RETURN jsonb_build_object('status','REJECTED','error','ACCOUNT_HAS_ACTIVE_AFFILIATED_WALLETS');
        END IF;
    END IF;

    v_keep := v_keep OR v_card.deleted_at IS NOT NULL OR v_account.deleted_at IS NOT NULL
        OR private.instrument_has_history_v1(v_user_id,v_id,v_type,NULL)
        OR (v_type='CARD' AND v_account.id IS NOT NULL
            AND private.instrument_has_history_v1(v_user_id,v_account.id,'ACCOUNT',v_id));

    IF v_keep AND v_physical_only THEN RETURN jsonb_build_object('status','REJECTED','error','CARD_HAS_HISTORY'); END IF;
    IF v_keep THEN
        v_outcome := 'HIDDEN';
        IF v_account.id IS NOT NULL THEN
            UPDATE public.accounts SET deleted_at=COALESCE(deleted_at,now()),is_archived=true,revision=revision+1,updated_at=now()
            WHERE id=v_account.id AND user_id=v_user_id RETURNING * INTO v_account;
            INSERT INTO internal.sync_changes(user_id,entity_type,entity_id,revision,operation,payload)
            VALUES(v_user_id,'ACCOUNT',v_account.id,v_account.revision,'UPSERT',internal.account_sync_projection_v1(v_account));
            v_revision := v_account.revision;
        END IF;
        IF v_type='CARD' THEN
            UPDATE public.cards SET deleted_at=COALESCE(deleted_at,now()),is_archived=true,revision=revision+1,updated_at=now()
            WHERE id=v_id AND user_id=v_user_id RETURNING * INTO v_card;
            INSERT INTO internal.sync_changes(user_id,entity_type,entity_id,revision,operation,payload)
            VALUES(v_user_id,'CARD',v_id,v_card.revision,'UPSERT',internal.card_sync_projection_v1(v_card));
            v_revision := v_card.revision;
        END IF;
    ELSE
        v_outcome := 'PHYSICAL';
        IF v_type='CARD' THEN
            v_revision := v_card.revision+1;
            DELETE FROM public.cards WHERE id=v_id AND user_id=v_user_id;
            INSERT INTO internal.sync_changes(user_id,entity_type,entity_id,revision,operation,payload)
            VALUES(v_user_id,'CARD',v_id,v_revision,'DELETE',jsonb_build_object('id',v_id));
        ELSE
            v_revision := v_account.revision+1;
        END IF;
        IF v_account.id IS NOT NULL THEN PERFORM private.delete_opening_only_account_v1(v_account); END IF;
    END IF;

    v_response := jsonb_build_object('status','APPLIED','instrument_id',v_id,'delete_outcome',v_outcome,'revision',v_revision);
    INSERT INTO internal.command_receipts(user_id,idempotency_key,command_type,request_hash,response_payload,status)
    VALUES(v_user_id,v_operation_id::text,'DELETE_INSTRUMENT',v_hash,v_response,'APPLIED');
    RETURN v_response;
END;
$$;
REVOKE ALL ON FUNCTION public.delete_financial_instrument_v1(jsonb) FROM PUBLIC, anon, service_role;
GRANT EXECUTE ON FUNCTION public.delete_financial_instrument_v1(jsonb) TO authenticated;

-- Existing queued DELETE_UNUSED_CARD commands use the same authoritative history checks.
CREATE OR REPLACE FUNCTION public.delete_unused_card_v1(p_command jsonb)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
    v_card_id uuid := (p_command->>'card_id')::uuid;
    v_response jsonb;
BEGIN
    IF v_card_id IS NULL THEN RAISE EXCEPTION 'INVALID_REQUEST: card_id is required'; END IF;
    v_response := public.delete_financial_instrument_v1(jsonb_build_object(
        'operation_id',md5('DELETE_UNUSED_CARD:' || v_card_id::text)::uuid,
        'instrument_id',v_card_id,'instrument_type','CARD','physical_only',true));
    IF v_response->>'status'='REJECTED' THEN
        IF v_response->>'error'='INSTRUMENT_NOT_FOUND' THEN RAISE EXCEPTION 'CARD_NOT_FOUND'; END IF;
        RAISE EXCEPTION '%', v_response->>'error';
    END IF;
    RETURN v_response || jsonb_build_object('card_id',v_card_id,'deleted',true);
END;
$$;

NOTIFY pgrst,'reload schema';
COMMIT;
