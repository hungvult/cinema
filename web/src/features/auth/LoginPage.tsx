import { Link, useLocation, useSearchParams } from "react-router";
import { Alert } from "../../shared/feedback";
import { PasswordField, TextField } from "../../shared/fields";
import { HallLayout } from "../../shared/HallLayout";
import { PageHeading } from "../../shared/PageHeading";
import { useForm } from "../../shared/useForm";
import { useAuth } from "./authContext";
import { safeReturnTo } from "./returnTo";

export function LoginPage() {
  const { state, logIn } = useAuth();
  const { search } = useLocation();
  const [params] = useSearchParams();
  const form = useForm({
    fields: ["email", "password"],
    validate: (values) => ({
      ...(!values.email.trim() && { email: "Vui lòng nhập email." }),
      ...(!values.password && { password: "Vui lòng nhập mật khẩu." }),
    }),
    submit: ({ email, password }) => logIn({ email: email.trim(), password }),
    attemptsPer: "email",
  });

  const cameFromProtectedPage = safeReturnTo(params.get("next")) !== null;
  const expired = state.status === "guest" && state.expired;

  return (
    <HallLayout>
      <PageHeading title="Đăng nhập" />
      {cameFromProtectedPage && (
        <p className="notice" role="status">
          {expired
            ? "Phiên đăng nhập đã hết hạn. Hãy đăng nhập lại."
            : "Hãy đăng nhập để mở trang này."}
        </p>
      )}
      <form className="form" {...form.formProps}>
        {form.alert && <Alert>{form.alert}</Alert>}
        <TextField
          label="Email"
          type="email"
          autoComplete="username"
          {...form.fieldProps("email")}
        />
        <PasswordField
          label="Mật khẩu"
          autoComplete="current-password"
          {...form.fieldProps("password")}
        />
        <button
          type="submit"
          className="button button-primary"
          disabled={form.disabled}
        >
          {form.pending ? "Đang đăng nhập…" : "Đăng nhập"}
        </button>
      </form>
      <p>
        Chưa có tài khoản?{" "}
        <Link to={{ pathname: "/register", search }}>Tạo tài khoản</Link>
      </p>
    </HallLayout>
  );
}
