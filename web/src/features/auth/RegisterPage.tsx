import { Link, useLocation } from "react-router";
import { Alert } from "../../shared/feedback";
import { HallLayout } from "../../shared/HallLayout";
import { PageHeading } from "../../shared/PageHeading";
import { useForm } from "../../shared/useForm";
import { AccountFields } from "./AccountFields";
import { ACCOUNT_FIELDS, validateAccount } from "./accountRules";
import { useAuth } from "./authContext";

export function RegisterPage() {
  const { register } = useAuth();
  const { search } = useLocation();
  const form = useForm({
    fields: ACCOUNT_FIELDS,
    validate: validateAccount,
    submit: ({ name, email, password }) =>
      register({ name: name.trim(), email: email.trim(), password }),
  });

  return (
    <HallLayout>
      <PageHeading title="Tạo tài khoản" />
      <form className="form" {...form.formProps}>
        {form.alert && <Alert>{form.alert}</Alert>}
        <AccountFields form={form} forSelf />
        <button
          type="submit"
          className="button button-primary"
          disabled={form.disabled}
        >
          {form.pending ? "Đang tạo tài khoản…" : "Tạo tài khoản"}
        </button>
      </form>
      <p>
        Đã có tài khoản?{" "}
        <Link to={{ pathname: "/login", search }}>Đăng nhập</Link>
      </p>
    </HallLayout>
  );
}
