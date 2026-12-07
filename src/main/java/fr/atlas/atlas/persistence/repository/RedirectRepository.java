package fr.atlas.atlas.persistence.repository;

import fr.atlas.atlas.persistence.entity.Redirect;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Redirections Wikipédia en cache (« USA » → États-Unis), identifiées par leur titre d'origine. Elles évitent de
 * redemander à Wikipédia où mène un titre déjà rencontré.
 */
public interface RedirectRepository extends JpaRepository<Redirect, String> {
}
