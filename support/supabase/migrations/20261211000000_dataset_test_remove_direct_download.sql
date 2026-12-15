-- Test-only: remove direct authenticated reads of default/test.txt.
DROP POLICY IF EXISTS "dataset test read test file" ON storage.objects;
