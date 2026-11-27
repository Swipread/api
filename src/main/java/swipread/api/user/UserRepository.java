package swipread.api.user;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, String> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    /** Rôle actuel du compte, vide si le compte n'existe plus. */
    @Query("select u.role from User u where u.id = :id")
    Optional<Role> findRoleById(String id);
}
