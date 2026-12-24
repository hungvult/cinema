package com.cinema.account.user;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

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
        .query((rs, row) -> new Credentials(toUser(rs, row), rs.getString("password_hash")))
        .optional();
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

  private static User toUser(ResultSet rs, int row) throws SQLException {
    return new User(
        rs.getLong("id"),
        rs.getString("name"),
        rs.getString("email"),
        Role.valueOf(rs.getString("role")),
        rs.getObject("created_at", OffsetDateTime.class).toInstant());
  }
}
