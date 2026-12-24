import { PasswordField, TextField } from "../../shared/fields";
import type { useForm } from "../../shared/useForm";
import { PASSWORD_HINT, type ACCOUNT_FIELDS } from "./accountRules";

type AccountForm = ReturnType<typeof useForm<(typeof ACCOUNT_FIELDS)[number]>>;

/** `forSelf` is false when an admin fills in someone else's details. */
export function AccountFields({
  form,
  forSelf,
}: {
  form: AccountForm;
  forSelf: boolean;
}) {
  return (
    <>
      <TextField
        label="Họ tên"
        type="text"
        autoComplete={forSelf ? "name" : "off"}
        {...form.fieldProps("name")}
      />
      <TextField
        label="Email"
        type="email"
        autoComplete={forSelf ? "username" : "off"}
        {...form.fieldProps("email")}
      />
      <PasswordField
        label="Mật khẩu"
        autoComplete="new-password"
        hint={PASSWORD_HINT}
        {...form.fieldProps("password")}
      />
    </>
  );
}
