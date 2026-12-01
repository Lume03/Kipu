CREATE TABLE public.movement_line_items (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_id uuid NOT NULL,
    transaction_id uuid NOT NULL,
    position integer NOT NULL CHECK (position BETWEEN 0 AND 99),
    description text NOT NULL CHECK (char_length(btrim(description)) BETWEEN 1 AND 120),
    quantity numeric NOT NULL CHECK (quantity > 0 AND quantity <= 100000 AND scale(quantity) <= 6),
    amount_minor bigint NOT NULL CHECK (amount_minor BETWEEN -99999999999 AND 99999999999),
    currency bpchar(3) NOT NULL REFERENCES public.currencies(code),
    created_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT movement_line_items_position_key UNIQUE (transaction_id, position),
    CONSTRAINT movement_line_items_transaction_fk
        FOREIGN KEY (owner_id, transaction_id) REFERENCES public.transactions(user_id, id) ON DELETE CASCADE
);

ALTER TABLE public.movement_line_items ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.movement_line_items FORCE ROW LEVEL SECURITY;
REVOKE ALL ON public.movement_line_items FROM PUBLIC, anon, authenticated;
GRANT SELECT ON public.movement_line_items TO authenticated;
CREATE POLICY movement_line_items_select_owner ON public.movement_line_items
    FOR SELECT TO authenticated USING (owner_id = (SELECT auth.uid()));

CREATE TABLE internal.movement_line_item_requests (
    owner_id uuid NOT NULL,
    request_id uuid NOT NULL,
    transaction_id uuid NOT NULL,
    items jsonb NOT NULL,
    PRIMARY KEY (owner_id, request_id),
    FOREIGN KEY (owner_id, transaction_id) REFERENCES public.transactions(user_id, id) ON DELETE CASCADE
);
CREATE INDEX movement_line_item_requests_transaction_idx
    ON internal.movement_line_item_requests (owner_id, transaction_id);
ALTER TABLE internal.movement_line_item_requests ENABLE ROW LEVEL SECURITY;
ALTER TABLE internal.movement_line_item_requests FORCE ROW LEVEL SECURITY;
REVOKE ALL ON internal.movement_line_item_requests FROM PUBLIC, anon, authenticated;

CREATE FUNCTION public.replace_movement_line_items(
    p_movement_id uuid, p_items jsonb, p_request_id uuid
) RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
    v_owner uuid := auth.uid();
    v_currency text;
    v_previous internal.movement_line_item_requests%ROWTYPE;
    v_item jsonb;
BEGIN
    IF v_owner IS NULL THEN
        RAISE EXCEPTION 'authentication required' USING ERRCODE = '42501';
    END IF;
    IF p_request_id IS NULL OR jsonb_typeof(p_items) IS DISTINCT FROM 'array' THEN
        RAISE EXCEPTION 'request id and item array required' USING ERRCODE = '22023';
    END IF;
    IF jsonb_array_length(p_items) > 100 THEN
        RAISE EXCEPTION 'at most 100 items allowed' USING ERRCODE = '22023';
    END IF;

    -- Serialize replacements for the same transaction and verify ownership before writing.
    SELECT currency_code::text INTO v_currency
    FROM public.transactions WHERE user_id = v_owner AND id = p_movement_id
    FOR NO KEY UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'transaction not found' USING ERRCODE = 'P0002';
    END IF;

    FOR v_item IN SELECT value FROM jsonb_array_elements(p_items) LOOP
        IF jsonb_typeof(v_item) IS DISTINCT FROM 'object'
            OR jsonb_typeof(v_item->'description') IS DISTINCT FROM 'string'
            OR char_length(v_item->>'description') > 120
            OR btrim(v_item->>'description') = ''
            OR (v_item->>'description') ~ '[[:cntrl:]]'
            OR jsonb_typeof(v_item->'quantity') IS DISTINCT FROM 'number'
            OR jsonb_typeof(v_item->'amount_minor') IS DISTINCT FROM 'number'
            OR (v_item->>'currency') IS DISTINCT FROM v_currency THEN
            RAISE EXCEPTION 'invalid line item' USING ERRCODE = '22023';
        END IF;
        IF (v_item->>'quantity')::numeric NOT BETWEEN 0.000001 AND 100000
            OR scale((v_item->>'quantity')::numeric) > 6
            OR (v_item->>'amount_minor')::numeric NOT BETWEEN -99999999999 AND 99999999999
            OR trunc((v_item->>'amount_minor')::numeric) <> (v_item->>'amount_minor')::numeric THEN
            RAISE EXCEPTION 'invalid line item' USING ERRCODE = '22023';
        END IF;
    END LOOP;

    INSERT INTO internal.movement_line_item_requests (owner_id, request_id, transaction_id, items)
    VALUES (v_owner, p_request_id, p_movement_id, p_items)
    ON CONFLICT (owner_id, request_id) DO NOTHING;
    IF NOT FOUND THEN
        SELECT * INTO STRICT v_previous FROM internal.movement_line_item_requests
        WHERE owner_id = v_owner AND request_id = p_request_id;
        IF v_previous.transaction_id <> p_movement_id OR v_previous.items <> p_items THEN
            RAISE EXCEPTION 'request id already used' USING ERRCODE = '22023';
        END IF;
        RETURN jsonb_build_object('status', 'DUPLICATE');
    END IF;

    DELETE FROM public.movement_line_items WHERE owner_id = v_owner AND transaction_id = p_movement_id;
    INSERT INTO public.movement_line_items (owner_id, transaction_id, position, description, quantity, amount_minor, currency)
    SELECT v_owner, p_movement_id, (items.ordinality - 1)::integer, btrim(items.value->>'description'),
        (items.value->>'quantity')::numeric, (items.value->>'amount_minor')::numeric::bigint, v_currency
    FROM jsonb_array_elements(p_items) WITH ORDINALITY AS items;

    RETURN jsonb_build_object('status', 'APPLIED');
END;
$$;

REVOKE ALL ON FUNCTION public.replace_movement_line_items(uuid, jsonb, uuid) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.replace_movement_line_items(uuid, jsonb, uuid) TO authenticated;

-- Covers the owner/transaction foreign key for joins, owner reads and parent deletes.
CREATE INDEX idx_movement_line_items_owner_transaction_fk
    ON public.movement_line_items (owner_id, transaction_id);
CREATE INDEX idx_movement_line_items_currency_fk
    ON public.movement_line_items (currency);
