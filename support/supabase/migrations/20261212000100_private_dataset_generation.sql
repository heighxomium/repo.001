-- Private dataset generations, the singleton active pointer and the authoritative approval
-- table (support/docs/temp/private-dataset-contract.md §5). TEST PHASE: open signup / automatic
-- approval still applies; see 20261212000000_dataset_test_phase_access.sql and the release
-- blocker recorded in the contract document.
--
-- Everything an ordinary user could write is read-only: approval, generation and activation
-- records are readable and writable only by service_role (the backend), never by anon or
-- authenticated users, directly or through a function they may call.

-- ---- Approval ---------------------------------------------------------------------------
-- One row per identity is the only positive authorization. No row means "not approved";
-- 'revoked' means an explicit revocation an operator recorded. The test-phase signup trigger
-- (20261212000000) wrote auto-approvals into dataset_access_test_phase; this migration copies
-- those rows once so the transition does not revoke the existing approved test account.
CREATE TABLE public.dataset_access_approvals (
  user_id uuid PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
  status text NOT NULL CHECK (status IN ('approved', 'revoked')),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);

ALTER TABLE public.dataset_access_approvals ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.dataset_access_approvals FROM PUBLIC, anon, authenticated;
GRANT SELECT, INSERT, UPDATE, DELETE ON public.dataset_access_approvals TO service_role;

INSERT INTO public.dataset_access_approvals (user_id, status, created_at, updated_at)
SELECT user_id, status, created_at, updated_at
FROM public.dataset_access_test_phase
ON CONFLICT (user_id) DO NOTHING;

-- ---- Generations ------------------------------------------------------------------------
CREATE TABLE public.dataset_generations (
  generation text PRIMARY KEY CHECK (generation ~ '^g-[0-9a-f]{32}$'),
  status text NOT NULL DEFAULT 'staged' CHECK (status IN ('staged', 'committed', 'retired', 'rejected')),
  file_count integer NOT NULL CHECK (file_count BETWEEN 1 AND 512),
  total_bytes bigint NOT NULL CHECK (total_bytes BETWEEN 1 AND 134217728),
  manifest_sha256 text NOT NULL CHECK (manifest_sha256 ~ '^[0-9a-f]{64}$'),
  manifest_path text NOT NULL,
  created_by text NOT NULL CHECK (length(created_by) BETWEEN 1 AND 128),
  created_at timestamptz NOT NULL DEFAULT now(),
  committed_at timestamptz,
  CHECK (manifest_path = 'datasets/' || generation || '/manifest.json')
);

CREATE INDEX dataset_generations_status_idx ON public.dataset_generations (status, created_at DESC);

-- Only the documented transitions are legal, and a generation's identity is frozen forever.
CREATE FUNCTION public.dataset_generations_guard() RETURNS trigger
LANGUAGE plpgsql SET search_path = '' AS $$
BEGIN
  IF TG_OP = 'UPDATE' THEN
    IF NEW.generation <> OLD.generation
      OR NEW.file_count <> OLD.file_count
      OR NEW.total_bytes <> OLD.total_bytes
      OR NEW.manifest_sha256 <> OLD.manifest_sha256
      OR NEW.manifest_path <> OLD.manifest_path
      OR NEW.created_by <> OLD.created_by
      OR NEW.created_at <> OLD.created_at THEN
      RAISE EXCEPTION 'generation identity is immutable';
    END IF;
    IF NEW.status = OLD.status THEN
      RETURN NEW;
    END IF;
    IF NOT (
      (OLD.status = 'staged' AND NEW.status IN ('committed', 'rejected'))
      OR (OLD.status = 'committed' AND NEW.status = 'retired')
    ) THEN
      RAISE EXCEPTION 'illegal generation status transition % -> %', OLD.status, NEW.status;
    END IF;
    IF NEW.status = 'committed' AND NEW.committed_at IS NULL THEN
      NEW.committed_at := now();
    END IF;
    RETURN NEW;
  END IF;
  RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION public.dataset_generations_guard() FROM PUBLIC, anon, authenticated;

CREATE TRIGGER dataset_generations_guard
BEFORE INSERT OR UPDATE ON public.dataset_generations
FOR EACH ROW EXECUTE FUNCTION public.dataset_generations_guard();

ALTER TABLE public.dataset_generations ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.dataset_generations FROM PUBLIC, anon, authenticated;
GRANT SELECT, INSERT, UPDATE ON public.dataset_generations TO service_role;

-- ---- Active pointer ---------------------------------------------------------------------
CREATE TABLE public.dataset_active_generation (
  slot boolean PRIMARY KEY DEFAULT true CHECK (slot),
  generation text NOT NULL REFERENCES public.dataset_generations (generation),
  previous1 text REFERENCES public.dataset_generations (generation),
  previous2 text REFERENCES public.dataset_generations (generation),
  generation_epoch bigint NOT NULL DEFAULT 1 CHECK (generation_epoch > 0),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CHECK (previous1 IS NULL OR previous1 <> generation),
  CHECK (previous2 IS NULL OR (previous1 IS NOT NULL AND previous2 <> previous1))
);

ALTER TABLE public.dataset_active_generation ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.dataset_active_generation FROM PUBLIC, anon, authenticated;
GRANT SELECT ON public.dataset_active_generation TO service_role;

CREATE TABLE public.dataset_activation_events (
  id bigserial PRIMARY KEY,
  generation text NOT NULL REFERENCES public.dataset_generations (generation),
  previous_generation text REFERENCES public.dataset_generations (generation),
  action text NOT NULL CHECK (action IN ('activate', 'rollback')),
  actor text NOT NULL CHECK (length(actor) BETWEEN 1 AND 128),
  epoch bigint NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);

ALTER TABLE public.dataset_activation_events ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.dataset_activation_events FROM PUBLIC, anon, authenticated;
GRANT SELECT ON public.dataset_activation_events TO service_role;

-- ---- Activation: one transaction with a compare-and-swap on the epoch -------------------
-- Called only by the publisher (service_role) after it has staged every object, read each one
-- back, and marked the generation committed. A stale epoch, an unknown candidate or an
-- uncommitted candidate fails closed and leaves the pointer untouched. expected_epoch = 0
-- performs the very first activation (no pointer yet); any later call must pass the epoch it
-- read. An already-active candidate is an idempotent success with no event written.
CREATE FUNCTION public.dataset_activate(candidate text, actor text, expected_epoch bigint)
RETURNS TABLE (generation text, previous1 text, previous2 text, generation_epoch bigint)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  pointer public.dataset_active_generation;
  candidate_row public.dataset_generations;
  action_name text;
BEGIN
  IF actor IS NULL OR length(actor) = 0 THEN
    RAISE EXCEPTION 'activation requires an actor';
  END IF;
  SELECT * INTO candidate_row FROM public.dataset_generations g
    WHERE g.generation = candidate FOR UPDATE;
  IF NOT FOUND THEN
    RAISE EXCEPTION 'unknown generation';
  END IF;
  IF candidate_row.status <> 'committed' THEN
    RAISE EXCEPTION 'generation is not committed';
  END IF;
  SELECT * INTO pointer FROM public.dataset_active_generation a WHERE a.slot FOR UPDATE;
  IF NOT FOUND THEN
    IF expected_epoch <> 0 THEN
      RAISE EXCEPTION 'no active generation pointer; expected_epoch must be 0';
    END IF;
    INSERT INTO public.dataset_active_generation (generation, generation_epoch)
      VALUES (candidate_row.generation, 1);
    INSERT INTO public.dataset_activation_events
      (generation, previous_generation, action, actor, epoch)
      VALUES (candidate_row.generation, NULL, 'activate', actor, 1);
    RETURN QUERY SELECT a.generation, a.previous1, a.previous2, a.generation_epoch
      FROM public.dataset_active_generation a WHERE a.slot;
    RETURN;
  END IF;
  IF pointer.generation_epoch <> expected_epoch THEN
    RAISE EXCEPTION 'stale activation epoch (expected %, current %)',
      expected_epoch, pointer.generation_epoch;
  END IF;
  IF pointer.generation = candidate_row.generation THEN
    RETURN QUERY SELECT pointer.generation, pointer.previous1, pointer.previous2,
      pointer.generation_epoch;
    RETURN;
  END IF;
  action_name := CASE WHEN candidate_row.generation = pointer.previous1
    THEN 'rollback' ELSE 'activate' END;
  UPDATE public.dataset_active_generation a
    SET previous2 = CASE WHEN candidate_row.generation = pointer.previous1
          THEN pointer.previous2 ELSE pointer.previous1 END,
        previous1 = pointer.generation,
        generation = candidate_row.generation,
        generation_epoch = pointer.generation_epoch + 1,
        updated_at = now()
    WHERE a.slot;
  INSERT INTO public.dataset_activation_events
    (generation, previous_generation, action, actor, epoch)
    VALUES (candidate_row.generation, pointer.generation, action_name, actor,
            pointer.generation_epoch + 1);
  RETURN QUERY SELECT a.generation, a.previous1, a.previous2, a.generation_epoch
    FROM public.dataset_active_generation a WHERE a.slot;
END;
$$;
REVOKE ALL ON FUNCTION public.dataset_activate(text, text, bigint) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.dataset_activate(text, text, bigint) TO service_role;

-- ---- The test-phase tables become read-only history -------------------------------------
-- Keep the rows (they are the transition record) but no client role may read or write them.
DO $$
BEGIN
  IF to_regclass('public.dataset_access_test_phase') IS NOT NULL THEN
    EXECUTE 'REVOKE ALL ON public.dataset_access_test_phase FROM PUBLIC, anon, authenticated';
    EXECUTE 'GRANT SELECT ON public.dataset_access_test_phase TO service_role';
  END IF;
  IF to_regclass('public.dataset_test_approvals') IS NOT NULL THEN
    EXECUTE 'DROP POLICY IF EXISTS "dataset test read own approval" ON public.dataset_test_approvals';
    EXECUTE 'REVOKE ALL ON public.dataset_test_approvals FROM PUBLIC, anon, authenticated';
  END IF;
END;
$$;
