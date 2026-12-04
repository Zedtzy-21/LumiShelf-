ALTER TABLE public.books
  ADD COLUMN IF NOT EXISTS published_year integer,
  ADD COLUMN IF NOT EXISTS description text;

UPDATE public.books
SET published_year = 1877,
    description = COALESCE(NULLIF(description, ''), 'Leo Tolstoy’s sweeping novel follows Anna Karenina and Konstantin Levin as their very different searches for love, family, and meaning unfold in nineteenth-century Russian society.')
WHERE lower(title) LIKE '%anna karenina%' OR gutenberg_id = 1399;

UPDATE public.books
SET published_year = 1605,
    description = COALESCE(NULLIF(description, ''), 'Miguel de Cervantes’s comic, influential novel follows an idealistic country gentleman and his practical squire as imagined chivalric adventures collide with everyday life.')
WHERE lower(title) LIKE '%don quixote%';

UPDATE public.books
SET published_year = 1835,
    description = COALESCE(NULLIF(description, ''), 'Hans Christian Andersen’s stories blend wonder, melancholy, and moral imagination, including enduring tales that helped shape modern literary fairy tales.')
WHERE lower(title) LIKE '%andersen%fairy tale%' OR gutenberg_id = 1597;

UPDATE public.books
SET published_year = 1887,
    description = COALESCE(NULLIF(description, ''), 'José Rizal’s novel portrays colonial rule in the Philippines through the return of Crisóstomo Ibarra, exposing social injustice and awakening reformist ideas.')
WHERE lower(title) LIKE '%social cancer%' OR gutenberg_id = 6737;

UPDATE public.books
SET published_year = 1891,
    description = COALESCE(NULLIF(description, ''), 'José Rizal’s sequel follows Simoun’s return to the Philippines and explores the consequences of oppression, revenge, and resistance.')
WHERE lower(title) LIKE '%reign of greed%' OR gutenberg_id = 10676;
