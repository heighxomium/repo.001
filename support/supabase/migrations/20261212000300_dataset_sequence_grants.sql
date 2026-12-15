-- Default privileges in this project grant anon/authenticated access to every new sequence.
-- The activation audit sequence must not be usable by client roles: only the backend writes
-- activation events, and only through dataset_activate().
REVOKE ALL ON SEQUENCE public.dataset_activation_events_id_seq FROM PUBLIC, anon, authenticated;
GRANT USAGE ON SEQUENCE public.dataset_activation_events_id_seq TO service_role;
