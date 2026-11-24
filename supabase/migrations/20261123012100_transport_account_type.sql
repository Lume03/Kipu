-- Commit the enum value before account functions use it.
ALTER TYPE public.account_type ADD VALUE IF NOT EXISTS 'TRANSPORT_CARD';
