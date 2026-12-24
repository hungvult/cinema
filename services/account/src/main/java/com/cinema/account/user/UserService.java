package com.cinema.account.user;

import com.cinema.account.error.ApiError;
import com.cinema.account.error.ApiException;
import com.cinema.account.error.ErrorCode;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class UserService {

  private final UserRepository users;
  private final PasswordEncoder passwordEncoder;

  UserService(UserRepository users, PasswordEncoder passwordEncoder) {
    this.users = users;
    this.passwordEncoder = passwordEncoder;
  }

  /** Relies on the unique constraint, so two requests at the same moment cannot both succeed. */
  public User create(CreateUserRequest request, Role role) {
    String hash = passwordEncoder.encode(request.password());
    try {
      return users.insert(request.name(), request.email(), hash, role);
    } catch (DuplicateKeyException e) {
      throw new ApiException(
          ErrorCode.EMAIL_TAKEN, new ApiError.Field("email", ErrorCode.EMAIL_TAKEN.message()));
    }
  }

  public Optional<User> find(long id) {
    return users.findById(id);
  }

  UserPage page(int page, int size) {
    var items =
        users.findNewestFirst(size, (long) page * size).stream().map(UserResponse::of).toList();
    long total = users.count();
    return new UserPage(items, page, size, total, Math.ceilDiv(total, size));
  }
}
