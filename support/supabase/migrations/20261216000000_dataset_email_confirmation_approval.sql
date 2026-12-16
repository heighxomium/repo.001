-- Approve an account only once its email address is confirmed through the email link.
--
-- Replaces 20261212000200_dataset_signup_approval_trigger.sql, which approved every account
-- at sign-up as a temporary test-phase rule. Sign-up alone no longer grants dataset access:
-- a row is written to public.dataset_access_approvals only when GoTrue sets
-- auth.users.email_confirmed_at, which happens when the user follows the confirmation link
-- sent to their inbox (GET /auth/v1/verify?type=signup) or a recovery link for an unconfirmed
-- account. Both require possession of the mailbox.
--
-- Properties kept from the previous trigger (contract §5.1):
--   * ON CONFLICT DO NOTHING. An account that already has a row -- including an explicit
--     'revoked' row -- is never overwritten. Revocation always wins.
--   * SECURITY DEFINER with an empty search_path, and EXECUTE revoked from PUBLIC, anon and
--     authenticated, so a client cannot call it directly.
--   * INSERT-only on the approvals table: it never runs on sign-in, token refresh or a
--     metadata edit, so a login can never re-approve an account.
CREATE FUNCTION public.dataset_on_email_confirmed_approval() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
BEGIN
  IF NEW.email_confirmed_at IS NULL THEN
    RETURN NEW;
  END IF;
  INSERT INTO public.dataset_access_approvals (user_id, status)
  VALUES (NEW.id, 'approved')
  ON CONFLICT (user_id) DO NOTHING;
  RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION public.dataset_on_email_confirmed_approval() FROM PUBLIC, anon, authenticated;

-- An account created already confirmed (admin-created or auto-confirmed insert).
DROP TRIGGER IF EXISTS dataset_on_signup_confirmed ON auth.users;
CREATE TRIGGER dataset_on_signup_confirmed AFTER INSERT ON auth.users
FOR EACH ROW WHEN (NEW.email_confirmed_at IS NOT NULL)
EXECUTE FUNCTION public.dataset_on_email_confirmed_approval();

-- The normal path: the confirmation link verifies the token and stamps email_confirmed_at.
DROP TRIGGER IF EXISTS dataset_on_email_confirmed ON auth.users;
CREATE TRIGGER dataset_on_email_confirmed AFTER UPDATE OF email_confirmed_at ON auth.users
FOR EACH ROW WHEN (OLD.email_confirmed_at IS NULL AND NEW.email_confirmed_at IS NOT NULL)
EXECUTE FUNCTION public.dataset_on_email_confirmed_approval();

-- Retire the test-phase auto-approval on sign-up.
DROP TRIGGER IF EXISTS dataset_on_signup_approval ON auth.users;
DROP FUNCTION IF EXISTS public.dataset_on_signup_approval();
