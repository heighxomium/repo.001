-- TEMPORARY TEST PHASE ONLY: every NEW signup receives approval.
-- Replace this rule and require email verification before any public release.
-- Existing users are not changed. Explicit revocation is never overwritten by the trigger.
CREATE TABLE public.dataset_access_test_phase (
  user_id uuid PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
  status text NOT NULL CHECK (status IN ('approved', 'revoked')),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);
ALTER TABLE public.dataset_access_test_phase ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.dataset_access_test_phase FROM PUBLIC, anon, authenticated;
GRANT SELECT, INSERT, UPDATE, DELETE ON public.dataset_access_test_phase TO service_role;

CREATE FUNCTION public.dataset_test_phase_on_signup() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
BEGIN
  INSERT INTO public.dataset_access_test_phase (user_id, status)
  VALUES (NEW.id, 'approved') ON CONFLICT (user_id) DO NOTHING;
  RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION public.dataset_test_phase_on_signup() FROM PUBLIC, anon, authenticated;
CREATE TRIGGER dataset_test_phase_on_signup AFTER INSERT ON auth.users
FOR EACH ROW EXECUTE FUNCTION public.dataset_test_phase_on_signup();
