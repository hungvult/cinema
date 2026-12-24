import { ROLE_LABELS } from "../../shared/roles";
import type { User } from "../../shared/types";

const dateFormat = new Intl.DateTimeFormat("vi-VN", {
  day: "2-digit",
  month: "2-digit",
  year: "numeric",
});

/**
 * Narrow screens stack each row with CSS, which would drop the table meaning
 * for screen readers in some browsers. The explicit roles keep it.
 */
export function UserTable({ users }: { users: User[] }) {
  return (
    <table className="users" role="table" aria-label="Danh sách tài khoản">
      <thead role="rowgroup">
        <tr role="row">
          <th role="columnheader">Họ tên</th>
          <th role="columnheader">Email</th>
          <th role="columnheader">Vai trò</th>
          <th role="columnheader">Ngày tạo</th>
        </tr>
      </thead>
      <tbody role="rowgroup">
        {users.map((user) => (
          <tr role="row" key={user.id}>
            <td role="cell" className="users-name">
              {user.name}
            </td>
            <td role="cell" className="users-email">
              {user.email}
            </td>
            <td role="cell" className="users-role">
              {ROLE_LABELS[user.role]}
            </td>
            <td role="cell" className="users-date">
              <time dateTime={user.createdAt}>
                {dateFormat.format(new Date(user.createdAt))}
              </time>
            </td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}
