package com.cinema.account.user;

import com.cinema.account.error.ApiException;
import com.cinema.account.error.ErrorCode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class UserRepository {

  private static final String COLUMNS = "id, name, email, role, created_at";

  private final JdbcClient jdbc;

  UserRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** Throws {@link org.springframework.dao.DuplicateKeyException} when the email is taken. */
  User insert(String name, String email, String passwordHash, Role role) {
    return jdbc.sql(
            "INSERT INTO users (name, email, password_hash, role) VALUES (?, ?, ?, ?) RETURNING "
                + COLUMNS)
        .params(name, email, passwordHash, role.name())
        .query(UserRepository::toUser)
        .single();
  }

  Optional<User> findById(long id) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM users WHERE id = ?")
        .param(id)
        .query(UserRepository::toUser)
        .optional();
  }

  public Optional<Credentials> findCredentialsByEmail(String email) {
    return jdbc.sql("SELECT " + COLUMNS + ", password_hash FROM users WHERE email = ?")
        .param(email)
        .query(UserRepository::toCredentials)
        .optional();
  }

  public Optional<Credentials> findCredentialsById(long id) {
    return jdbc.sql("SELECT " + COLUMNS + ", password_hash FROM users WHERE id = ?")
        .param(id)
        .query(UserRepository::toCredentials)
        .optional();
  }

  /**
   * Whether the hash is still the stored one. Waits for a change that is not committed yet, which a
   * plain read would not notice.
   */
  public boolean isCurrentHash(long id, String hash) {
    return jdbc.sql("SELECT password_hash FROM users WHERE id = ? FOR SHARE")
        .param(id)
        .query(String.class)
        .optional()
        .filter(hash::equals)
        .isPresent();
  }

  /**
   * Also ends every session of the user. Returns false and changes nothing when the old hash is no
   * longer the stored one, so only one of two parallel changes succeeds. Refuses the change when
   * the session that asks for it has ended in the meantime, for example by a logout.
   */
  @Transactional
  public boolean replacePassword(long id, String oldHash, String newHash, String ownSessionId) {
    int updated =
        jdbc.sql("UPDATE users SET password_hash = ? WHERE id = ? AND password_hash = ?")
            .params(newHash, id, oldHash)
            .update();
    if (updated == 0) {
      return false;
    }
    // The principal name of a session is the user ID.
    List<String> ended =
        jdbc.sql("DELETE FROM spring_session WHERE principal_name = ? RETURNING session_id")
            .param(Long.toString(id))
            .query(String.class)
            .list();
    if (!ended.contains(ownSessionId)) {
      // Thrown, so that the transaction is rolled back.
      throw new ApiException(ErrorCode.UNAUTHENTICATED);
    }
    return true;
  }

  /** IDs only grow, so ordering by them gives the newest first and uses the primary key. */
  List<User> findNewestFirst(int limit, long offset) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM users ORDER BY id DESC LIMIT ? OFFSET ?")
        .params(limit, offset)
        .query(UserRepository::toUser)
        .list();
  }

  long count() {
    return jdbc.sql("SELECT count(*) FROM users").query(Long.class).single();
  }

  boolean adminExists() {
    return jdbc.sql("SELECT EXISTS (SELECT 1 FROM users WHERE role = 'ADMIN')")
        .query(Boolean.class)
        .single();
  }

  private static Credentials toCredentials(ResultSet rs, int row) throws SQLException {
    return new Credentials(toUser(rs, row), rs.getString("password_hash"));
  }

  private static User toUser(ResultSet rs, int row) throws SQLException {
    return new User(
        rs.getLong("id"),
        rs.getString("name"),
        rs.getString("email"),
        Role.valueOf(rs.getString("role")),
        rs.getObject("created_at", OffsetDateTime.class).toInstant());
  }
}
