CREATE OR REPLACE FUNCTION public.is_lumishelf_admin()
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public, auth
AS $$
  SELECT
    COALESCE(auth.jwt() -> 'app_metadata' ->> 'role' = 'admin', false)
    OR EXISTS (
      SELECT 1
      FROM public.profiles
      WHERE id = auth.uid()
        AND role = 'admin'
    );
$$;

REVOKE ALL ON FUNCTION public.is_lumishelf_admin() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.is_lumishelf_admin() TO authenticated;

ALTER TABLE public.books ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.favorites ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.downloads ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "books_public_read" ON public.books;
CREATE POLICY "books_public_read"
  ON public.books
  FOR SELECT
  TO anon, authenticated
  USING (true);

DROP POLICY IF EXISTS "books_admin_insert" ON public.books;
CREATE POLICY "books_admin_insert"
  ON public.books
  FOR INSERT
  TO authenticated
  WITH CHECK (public.is_lumishelf_admin());

DROP POLICY IF EXISTS "books_admin_update" ON public.books;
CREATE POLICY "books_admin_update"
  ON public.books
  FOR UPDATE
  TO authenticated
  USING (public.is_lumishelf_admin())
  WITH CHECK (public.is_lumishelf_admin());

DROP POLICY IF EXISTS "books_admin_delete" ON public.books;
CREATE POLICY "books_admin_delete"
  ON public.books
  FOR DELETE
  TO authenticated
  USING (public.is_lumishelf_admin());

DROP POLICY IF EXISTS "favorites_select_own" ON public.favorites;
CREATE POLICY "favorites_select_own"
  ON public.favorites
  FOR SELECT
  TO authenticated
  USING (auth.uid() = user_id);

DROP POLICY IF EXISTS "favorites_insert_own" ON public.favorites;
CREATE POLICY "favorites_insert_own"
  ON public.favorites
  FOR INSERT
  TO authenticated
  WITH CHECK (auth.uid() = user_id);

DROP POLICY IF EXISTS "favorites_delete_own" ON public.favorites;
CREATE POLICY "favorites_delete_own"
  ON public.favorites
  FOR DELETE
  TO authenticated
  USING (auth.uid() = user_id);

DROP POLICY IF EXISTS "downloads_select_own" ON public.downloads;
CREATE POLICY "downloads_select_own"
  ON public.downloads
  FOR SELECT
  TO authenticated
  USING (auth.uid() = user_id);

DROP POLICY IF EXISTS "downloads_insert_own" ON public.downloads;
CREATE POLICY "downloads_insert_own"
  ON public.downloads
  FOR INSERT
  TO authenticated
  WITH CHECK (auth.uid() = user_id);

DO $$
DECLARE
  book_id_type text;
BEGIN
  SELECT format_type(attribute.atttypid, attribute.atttypmod)
  INTO book_id_type
  FROM pg_attribute AS attribute
  WHERE attribute.attrelid = 'public.books'::regclass
    AND attribute.attname = 'id'
    AND NOT attribute.attisdropped;

  IF book_id_type IS NULL THEN
    RAISE EXCEPTION 'public.books.id was not found';
  END IF;

  EXECUTE format(
    'CREATE TABLE IF NOT EXISTS public.reading_progress (
       user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
       book_id %s NOT NULL REFERENCES public.books(id) ON DELETE CASCADE,
       last_chapter integer NOT NULL DEFAULT 1 CHECK (last_chapter > 0),
       progress_percent numeric(5,2) NOT NULL DEFAULT 0
         CHECK (progress_percent >= 0 AND progress_percent <= 100),
       updated_at timestamptz NOT NULL DEFAULT now(),
       PRIMARY KEY (user_id, book_id)
     )',
    book_id_type
  );
END;
$$;

ALTER TABLE public.reading_progress ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "reading_progress_select_own" ON public.reading_progress;
CREATE POLICY "reading_progress_select_own"
  ON public.reading_progress
  FOR SELECT
  TO authenticated
  USING (auth.uid() = user_id);

DROP POLICY IF EXISTS "reading_progress_insert_own" ON public.reading_progress;
CREATE POLICY "reading_progress_insert_own"
  ON public.reading_progress
  FOR INSERT
  TO authenticated
  WITH CHECK (auth.uid() = user_id);

DROP POLICY IF EXISTS "reading_progress_update_own" ON public.reading_progress;
CREATE POLICY "reading_progress_update_own"
  ON public.reading_progress
  FOR UPDATE
  TO authenticated
  USING (auth.uid() = user_id)
  WITH CHECK (auth.uid() = user_id);

DROP POLICY IF EXISTS "reading_progress_delete_own" ON public.reading_progress;
CREATE POLICY "reading_progress_delete_own"
  ON public.reading_progress
  FOR DELETE
  TO authenticated
  USING (auth.uid() = user_id);

DO $$
BEGIN
  IF to_regclass('public.profiles') IS NOT NULL THEN
    EXECUTE 'ALTER TABLE public.profiles ENABLE ROW LEVEL SECURITY';
    EXECUTE 'DROP POLICY IF EXISTS "profiles_select_own" ON public.profiles';
    EXECUTE
      'CREATE POLICY "profiles_select_own" ON public.profiles
       FOR SELECT TO authenticated USING (auth.uid() = id)';
  END IF;
END;
$$;
