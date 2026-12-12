-- Move the TEMPORARY test-phase auto-approval onto the authoritative approval table.
--
-- This is deliberately the same intentionally-open rule as 20261212000000, and it is only
-- correct for the test phase: anyone who can sign up is approved, and a revoked person can
-- register a new identity. Release blocker (contract §10, plan §1): replace this with a
-- reviewed, trusted approval source before any public release.
--
-- Properties this trigger keeps (contract §5.1):
--   * INSERT on auth.users only. It never runs on sign-in, token refresh or a metadata edit,
--     so a login can never re-approve an account.
--   * ON CONFLICT DO NOTHING. An account whose row already exists -- including an explicit
--     'revoked' row -- is never overwritten. Revocation always wins over automatic approval.
--   * SECURITY DEFINER with an empty search_path, and EXECUTE granted to nobody but the owner
--     and service_role, so a client cannot call it directly.
CREATE FUNCTION public.dataset_on_signup_approval() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
BEGIN
  INSERT INTO public.dataset_access_approvals (user_id, status)
  VALUES (NEW.id, 'approved')
  ON CONFLICT (user_id) DO NOTHING;
  RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION public.dataset_on_signup_approval() FROM PUBLIC, anon, authenticated;

DROP TRIGGER IF EXISTS dataset_test_phase_on_signup ON auth.users;
CREATE TRIGGER dataset_on_signup_approval AFTER INSERT ON auth.users
FOR EACH ROW EXECUTE FUNCTION public.dataset_on_signup_approval();
