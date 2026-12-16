-- Garbage collection for registered generations only. A committed generation older
-- than seven days may be retired once outside the retained pointer; seven days after
-- retirement its Storage objects may be deleted. Previously retired rows receive a
-- new seven-day grace at migration. Unregistered and staged prefixes are never collected.
ALTER TABLE public.dataset_generations ADD COLUMN retired_at timestamptz;
ALTER TABLE public.dataset_generations ADD COLUMN gc_completed_at timestamptz;
UPDATE public.dataset_generations SET retired_at = now() WHERE status = 'retired';

-- Append-only audit log for GC retirement and completion decisions, written only by the
-- SECURITY DEFINER RPCs below (mirrors dataset_activation_events).
CREATE TABLE public.dataset_gc_events (
  id bigserial PRIMARY KEY,
  generation text NOT NULL REFERENCES public.dataset_generations (generation),
  action text NOT NULL CHECK (action IN ('retire', 'complete')),
  actor text NOT NULL DEFAULT 'dataset_gc' CHECK (length(actor) BETWEEN 1 AND 128),
  objects_deleted integer CHECK (objects_deleted IS NULL OR objects_deleted >= 0),
  created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX dataset_gc_events_generation_idx
  ON public.dataset_gc_events (generation, created_at DESC);
ALTER TABLE public.dataset_gc_events ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.dataset_gc_events FROM PUBLIC, anon, authenticated;
GRANT SELECT ON public.dataset_gc_events TO service_role;

CREATE FUNCTION public.dataset_gc_stamp_retirement() RETURNS trigger
LANGUAGE plpgsql SET search_path = '' AS $$
BEGIN
  IF NEW.status = 'retired' AND OLD.status <> 'retired' THEN
    NEW.retired_at := now();
    NEW.gc_completed_at := NULL;
  ELSIF NEW.retired_at IS DISTINCT FROM OLD.retired_at THEN
    RAISE EXCEPTION 'retirement timestamp is immutable';
  ELSIF OLD.gc_completed_at IS NOT NULL
    AND NEW.gc_completed_at IS DISTINCT FROM OLD.gc_completed_at THEN
    RAISE EXCEPTION 'gc completion timestamp is immutable';
  END IF;
  RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION public.dataset_gc_stamp_retirement() FROM PUBLIC, anon, authenticated;
CREATE TRIGGER dataset_gc_stamp_retirement BEFORE UPDATE ON public.dataset_generations
FOR EACH ROW EXECUTE FUNCTION public.dataset_gc_stamp_retirement();

-- Only the backend can enumerate potential work. This snapshot is not permission to
-- delete: every item must subsequently pass dataset_gc_claim under row locks.
CREATE FUNCTION public.dataset_gc_candidates()
RETURNS TABLE (generation text)
LANGUAGE sql SECURITY DEFINER SET search_path = '' AS $$
  SELECT g.generation FROM public.dataset_generations g
  CROSS JOIN public.dataset_active_generation p
  WHERE p.slot AND g.generation <> p.generation
    AND g.generation IS DISTINCT FROM p.previous1
    AND g.generation IS DISTINCT FROM p.previous2
    AND g.gc_completed_at IS NULL
    AND ((g.status = 'committed' AND g.committed_at < now() - interval '7 days')
      OR (g.status = 'retired' AND g.retired_at < now() - interval '7 days'))
  ORDER BY coalesce(g.retired_at, g.committed_at), g.generation LIMIT 100;
$$;
REVOKE ALL ON FUNCTION public.dataset_gc_candidates() FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.dataset_gc_candidates() TO service_role;

-- Lock in the same order as dataset_activate: candidate, then pointer. A retired
-- generation cannot transition back to committed, so once claimed it cannot be
-- activated while object deletion is in progress. An abandoned publisher attempting
-- activation after its generation is retired fails closed, with the pointer unchanged.
CREATE FUNCTION public.dataset_gc_claim(candidate text) RETURNS text
LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE g public.dataset_generations; p public.dataset_active_generation;
BEGIN
  SELECT * INTO g FROM public.dataset_generations WHERE generation = candidate FOR UPDATE;
  IF NOT FOUND THEN RETURN 'skip'; END IF;
  SELECT * INTO p FROM public.dataset_active_generation WHERE slot FOR UPDATE;
  IF NOT FOUND OR candidate IS NOT DISTINCT FROM p.generation OR candidate IS NOT DISTINCT FROM p.previous1 OR candidate IS NOT DISTINCT FROM p.previous2
     OR g.gc_completed_at IS NOT NULL THEN RETURN 'skip'; END IF;
  IF g.status = 'committed' AND g.committed_at < now() - interval '7 days' THEN
    UPDATE public.dataset_generations SET status = 'retired' WHERE generation = candidate;
    INSERT INTO public.dataset_gc_events (generation, action, actor)
      VALUES (candidate, 'retire', 'dataset_gc');
    RETURN 'waiting';
  END IF;
  IF g.status = 'retired' AND g.retired_at < now() - interval '7 days' THEN RETURN 'ready'; END IF;
  RETURN 'skip';
END;
$$;
REVOKE ALL ON FUNCTION public.dataset_gc_claim(text) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.dataset_gc_claim(text) TO service_role;

-- Called only after the Storage API confirms that the entire prefix is empty.
CREATE FUNCTION public.dataset_gc_complete(candidate text, deleted_count integer DEFAULT NULL)
RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE g public.dataset_generations; p public.dataset_active_generation;
BEGIN
  IF deleted_count IS NOT NULL AND deleted_count < 0 THEN
    RAISE EXCEPTION 'deleted_count must be non-negative';
  END IF;
  SELECT * INTO g FROM public.dataset_generations WHERE generation = candidate FOR UPDATE;
  IF NOT FOUND THEN RETURN false; END IF;
  SELECT * INTO p FROM public.dataset_active_generation WHERE slot FOR UPDATE;
  IF NOT FOUND OR candidate IS NOT DISTINCT FROM p.generation OR candidate IS NOT DISTINCT FROM p.previous1 OR candidate IS NOT DISTINCT FROM p.previous2
     OR g.status <> 'retired' OR g.retired_at IS NULL OR g.retired_at >= now() - interval '7 days'
     OR g.gc_completed_at IS NOT NULL
     THEN RETURN false; END IF;
  UPDATE public.dataset_generations SET gc_completed_at = now() WHERE generation = candidate;
  INSERT INTO public.dataset_gc_events (generation, action, actor, objects_deleted)
    VALUES (candidate, 'complete', 'dataset_gc', deleted_count);
  RETURN true;
END;
$$;
REVOKE ALL ON FUNCTION public.dataset_gc_complete(text, integer) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.dataset_gc_complete(text, integer) TO service_role;
