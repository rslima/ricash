INSERT INTO public.users (id) VALUES (:id)
ON CONFLICT (id) DO NOTHING
