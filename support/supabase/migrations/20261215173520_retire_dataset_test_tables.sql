-- Apply only after retiring the dataset-access and dataset-test-download Edge functions.
-- The current dataset-delivery endpoint uses dataset_access_approvals instead.
DROP TRIGGER IF EXISTS dataset_test_phase_on_signup ON auth.users;
DROP FUNCTION IF EXISTS public.dataset_test_phase_on_signup();
DROP TABLE IF EXISTS public.dataset_access_test_phase;
DROP TABLE IF EXISTS public.dataset_test_approvals;
