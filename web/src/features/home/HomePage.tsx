import { Link } from "react-router";
import { HallLayout } from "../../shared/HallLayout";
import { PageHeading } from "../../shared/PageHeading";
import { ROLE_LABELS } from "../../shared/roles";
import { useAuth } from "../auth/authContext";

export function HomePage() {
  const { state } = useAuth();

  if (state.status !== "user") {
    return (
      <HallLayout>
        <PageHeading title="Chào bạn" />
        <p>Hãy đăng nhập, hoặc tạo tài khoản nếu bạn chưa có.</p>
        <p className="actions">
          <Link className="button button-primary" to="/login">
            Đăng nhập
          </Link>
          <Link className="button" to="/register">
            Tạo tài khoản
          </Link>
        </p>
      </HallLayout>
    );
  }

  const { name, email, role } = state.user;
  return (
    <HallLayout>
      <PageHeading title={`Chào ${name}`} />
      <dl className="details">
        <dt>Vai trò</dt>
        <dd>{ROLE_LABELS[role]}</dd>
        <dt>Email</dt>
        <dd>{email}</dd>
      </dl>
    </HallLayout>
  );
}
