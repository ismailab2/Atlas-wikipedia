package fr.atlas.atlas.persistence.repository;

import fr.atlas.atlas.persistence.entity.Redirect;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RedirectRepository extends JpaRepository<Redirect, String> {
}
