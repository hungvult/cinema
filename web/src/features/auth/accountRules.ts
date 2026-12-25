import type { Errors } from "../../shared/useForm";

export const PASSWORD_HINT = "Từ 12 đến 128 ký tự.";
export const ACCOUNT_FIELDS = ["name", "email", "password"] as const;

type AccountField = (typeof ACCOUNT_FIELDS)[number];

/** Quick feedback before sending. The server applies the same limits and has the last word. */
export function validateAccount(
  values: Record<AccountField, string>,
): Errors<AccountField> {
  const errors: Errors<AccountField> = {};
  const name = values.name.trim();
  const email = values.email.trim();
  const { password } = values;

  if (!name) errors.name = "Vui lòng nhập họ tên.";
  else if (name.length > 100)
    errors.name = "Họ tên không được dài quá 100 ký tự.";
  else if (!/[\p{L}\p{N}]/u.test(name)) {
    errors.name = "Họ tên phải có ít nhất một chữ cái hoặc chữ số.";
  }

  if (!email) errors.email = "Vui lòng nhập email.";
  else if (email.length > 254)
    errors.email = "Email không được dài quá 254 ký tự.";
  else if (!/^[\x21-\x7E]+$/.test(email)) {
    errors.email =
      "Email chỉ gồm chữ không dấu, chữ số và ký hiệu, không có khoảng trắng.";
  } else if (!/^[^@]+@[^@]+$/.test(email))
    errors.email = "Email không đúng định dạng.";

  const invalid = passwordError(password);
  if (invalid) errors.password = invalid;

  return errors;
}

/** The rules for a password that someone chooses. */
export function passwordError(password: string): string | undefined {
  if (!password) return "Vui lòng nhập mật khẩu.";
  if (password.length < 12 || password.length > 128)
    return "Mật khẩu phải có từ 12 đến 128 ký tự.";
  return undefined;
}
