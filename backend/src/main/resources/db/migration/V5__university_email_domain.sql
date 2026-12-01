ALTER TABLE utilisateur DROP CONSTRAINT utilisateur_email_check;

UPDATE utilisateur
SET email = regexp_replace(email, '@usms\.ma$', '@usms.ac.ma')
WHERE email ~ '@usms\.ma$';

ALTER TABLE utilisateur
    ADD CONSTRAINT utilisateur_email_university_domain_check
    CHECK (email = lower(email) AND email ~ '^[^@[:space:]]+@usms\.ac\.ma$');
