CREATE TABLE public.movement_receipt_keys (
    owner_id uuid NOT NULL,
    transaction_id uuid NOT NULL,
    receipt_key text NOT NULL CHECK (receipt_key ~ '^[0-9]{11}/[BF][A-Z0-9]{3}-[1-9][0-9]{0,7}$'),
    PRIMARY KEY (owner_id, transaction_id),
    FOREIGN KEY (owner_id, transaction_id) REFERENCES public.transactions(user_id, id) ON DELETE CASCADE
);

CREATE INDEX movement_receipt_keys_lookup_idx ON public.movement_receipt_keys (owner_id, receipt_key);
ALTER TABLE public.movement_receipt_keys ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.movement_receipt_keys FORCE ROW LEVEL SECURITY;
REVOKE ALL ON public.movement_receipt_keys FROM PUBLIC, anon, authenticated;
GRANT SELECT ON public.movement_receipt_keys TO authenticated;
CREATE POLICY movement_receipt_keys_select_owner ON public.movement_receipt_keys
    FOR SELECT TO authenticated USING (owner_id = (SELECT auth.uid()));

-- Keep the original RPC signature for existing clients. Confirmed receipts use the same outbox.
CREATE FUNCTION public.replace_movement_line_items(
    p_movement_id uuid, p_items jsonb, p_request_id uuid, p_receipt_key text
) RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
    v_owner uuid := auth.uid();
    v_result jsonb;
BEGIN
    IF p_receipt_key IS NULL OR p_receipt_key !~ '^[0-9]{11}/[BF][A-Z0-9]{3}-[1-9][0-9]{0,7}$' THEN
        RAISE EXCEPTION 'invalid receipt key' USING ERRCODE = '22023';
    END IF;
    v_result := public.replace_movement_line_items(p_movement_id, p_items, p_request_id);
    INSERT INTO public.movement_receipt_keys (owner_id, transaction_id, receipt_key)
    VALUES (v_owner, p_movement_id, p_receipt_key)
    ON CONFLICT (owner_id, transaction_id) DO NOTHING;
    IF NOT FOUND AND NOT EXISTS (
        SELECT 1 FROM public.movement_receipt_keys
        WHERE owner_id = v_owner AND transaction_id = p_movement_id AND receipt_key = p_receipt_key
    ) THEN
        RAISE EXCEPTION 'receipt key already recorded' USING ERRCODE = '22023';
    END IF;
    RETURN v_result;
END;
$$;

REVOKE ALL ON FUNCTION public.replace_movement_line_items(uuid, jsonb, uuid, text) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.replace_movement_line_items(uuid, jsonb, uuid, text) TO authenticated;
