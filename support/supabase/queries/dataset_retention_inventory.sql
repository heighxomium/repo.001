-- READ ONLY. Export the single `inventory` JSON value for dataset_retention_plan.py.
-- This snapshot is for review, never a safe deletion authorization: writes may race it.
WITH pointer AS (
  SELECT generation, previous1, previous2, generation_epoch
  FROM public.dataset_active_generation WHERE slot = true
), prefixes AS (
  SELECT split_part(name, '/', 2) AS generation, count(*) AS objects,
         max(updated_at) AS newest_object_at
  FROM storage.objects
  WHERE bucket_id = 'default' AND name LIKE 'datasets/%'
  GROUP BY 1
)
SELECT jsonb_build_object(
  'captured_at', now(),
  'pointers', coalesce((SELECT jsonb_agg(to_jsonb(pointer)) FROM pointer), '[]'::jsonb),
  'prefixes', coalesce((
    SELECT jsonb_agg(jsonb_build_object(
      'generation', p.generation, 'objects', p.objects, 'newest_object_at', p.newest_object_at,
      'status', g.status, 'created_at', g.created_at
    ) ORDER BY p.generation)
    FROM prefixes p LEFT JOIN public.dataset_generations g ON g.generation = p.generation
  ), '[]'::jsonb)
) AS inventory;
