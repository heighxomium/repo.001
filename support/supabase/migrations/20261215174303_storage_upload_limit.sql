-- Match the publisher, delivery and client contract's 8 MiB per-object ceiling.
-- Storage's configured global limit can be lower; it remains authoritative in that case.
DO $$
BEGIN
  UPDATE storage.buckets SET file_size_limit = 8388608 WHERE id = 'default';
  IF NOT FOUND THEN
    RAISE EXCEPTION 'default storage bucket does not exist';
  END IF;
END;
$$;
