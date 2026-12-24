import { useEffect, useRef } from "react";
import { apiPost, isApiError } from "../../shared/api";
import { Alert } from "../../shared/feedback";
import type { User } from "../../shared/types";
import { useForm } from "../../shared/useForm";
import { AccountFields } from "../auth/AccountFields";
import { ACCOUNT_FIELDS, validateAccount } from "../auth/accountRules";
import { useAuth } from "../auth/authContext";

interface Props {
  onCreated: (user: User) => void;
  onCancel: () => void;
  onForbidden: () => void;
}

export function NewStaffForm({ onCreated, onCancel, onForbidden }: Props) {
  const { withSession } = useAuth();
  const mounted = useRef(false);
  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

  const form = useForm({
    fields: ACCOUNT_FIELDS,
    validate: validateAccount,
    async submit({ name, email, password }) {
      const account = { name: name.trim(), email: email.trim(), password };
      try {
        const user = await withSession(() =>
          apiPost<User>("/api/admin/users", account),
        );
        // The admin may have left the page in the meantime.
        if (mounted.current) onCreated(user);
      } catch (error) {
        if (isApiError(error, "FORBIDDEN")) onForbidden();
        throw error;
      }
    },
  });

  const { focus } = form;
  useEffect(() => focus("name"), [focus]);

  return (
    <section className="new-staff" aria-labelledby="new-staff-title">
      <h2 id="new-staff-title">Tài khoản nhân viên mới</h2>
      <form className="form" {...form.formProps}>
        {form.alert && <Alert>{form.alert}</Alert>}
        <AccountFields form={form} forSelf={false} />
        <div className="actions">
          <button
            type="submit"
            className="button button-primary"
            disabled={form.disabled}
          >
            {form.pending ? "Đang tạo tài khoản…" : "Tạo tài khoản"}
          </button>
          <button
            type="button"
            className="button"
            disabled={form.pending}
            onClick={onCancel}
          >
            Hủy
          </button>
        </div>
      </form>
    </section>
  );
}
