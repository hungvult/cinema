import { useEffect, useRef, useState } from "react";
import { Link, useLocation } from "react-router";
import { Alert } from "../../shared/feedback";
import { PasswordField } from "../../shared/fields";
import { HallLayout } from "../../shared/HallLayout";
import { PageHeading } from "../../shared/PageHeading";
import { useForm, type Errors } from "../../shared/useForm";
import { PASSWORD_HINT, passwordError } from "./accountRules";
import { useAuth } from "./authContext";

export function ChangePasswordPage() {
  const { key } = useLocation();
  const [visit, setVisit] = useState(key);
  const [changed, setChanged] = useState(false);

  // The link in the header leads here again and should offer the form again.
  if (key !== visit) {
    setVisit(key);
    setChanged(false);
  }

  return (
    <HallLayout>
      <PageHeading title="Đổi mật khẩu" />
      {changed ? (
        <Success />
      ) : (
        <ChangePasswordForm onChanged={() => setChanged(true)} />
      )}
    </HallLayout>
  );
}

const FIELDS = ["currentPassword", "newPassword"] as const;

type Field = (typeof FIELDS)[number];

function ChangePasswordForm({ onChanged }: { onChanged: () => void }) {
  const { state, changePassword } = useAuth();
  const form = useForm({
    fields: FIELDS,
    validate,
    async submit(passwords) {
      await changePassword(passwords);
      onChanged();
    },
  });

  return (
    <form className="form" {...form.formProps}>
      {form.alert && <Alert>{form.alert}</Alert>}
      {/* Tells password managers which entry to update. */}
      <input
        type="text"
        name="username"
        autoComplete="username"
        value={state.status === "user" ? state.user.email : ""}
        readOnly
        hidden
      />
      <PasswordField
        label="Mật khẩu hiện tại"
        autoComplete="current-password"
        {...form.fieldProps("currentPassword")}
      />
      <PasswordField
        label="Mật khẩu mới"
        autoComplete="new-password"
        hint={PASSWORD_HINT}
        {...form.fieldProps("newPassword")}
      />
      <button
        type="submit"
        className="button button-primary"
        disabled={form.disabled}
      >
        {form.pending ? "Đang đổi mật khẩu…" : "Đổi mật khẩu"}
      </button>
    </form>
  );
}

function Success() {
  const message = useRef<HTMLParagraphElement>(null);

  // The form had the focus and is gone. Moving it here also reads the message out.
  useEffect(() => message.current?.focus(), []);

  return (
    <>
      <p ref={message} className="notice" role="status" tabIndex={-1}>
        Đã đổi mật khẩu. Các thiết bị khác đã được đăng xuất.
      </p>
      <p>
        <Link to="/">Về trang chủ</Link>
      </p>
    </>
  );
}

function validate({
  currentPassword,
  newPassword,
}: Record<Field, string>): Errors<Field> {
  const errors: Errors<Field> = {};
  if (!currentPassword)
    errors.currentPassword = "Vui lòng nhập mật khẩu hiện tại.";

  const invalid = passwordError(newPassword);
  if (invalid) errors.newPassword = invalid;
  else if (newPassword === currentPassword)
    errors.newPassword = "Mật khẩu mới phải khác mật khẩu hiện tại.";
  return errors;
}
