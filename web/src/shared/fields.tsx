import { useId, useState, type InputHTMLAttributes } from "react";

interface FieldProps extends Omit<
  InputHTMLAttributes<HTMLInputElement>,
  "onChange"
> {
  label: string;
  hint?: string;
  error?: string | undefined;
  onChange: (value: string) => void;
}

export function TextField({ label, ...rest }: FieldProps) {
  const id = useId();
  return (
    <div className="field">
      <label htmlFor={id}>{label}</label>
      <FieldInput id={id} {...rest} />
    </div>
  );
}

export function PasswordField({ label, ...rest }: Omit<FieldProps, "type">) {
  const id = useId();
  const [visible, setVisible] = useState(false);
  return (
    <div className="field">
      <div className="field-top">
        <label htmlFor={id}>{label}</label>
        <button
          type="button"
          className="text-button"
          onClick={() => setVisible(!visible)}
        >
          {visible ? "Ẩn" : "Hiện"}{" "}
          {/* Not an aria-label, which lookups by label would find beside the input. */}
          <span className="visually-hidden">{label.toLowerCase()}</span>
        </button>
      </div>
      <FieldInput id={id} {...rest} type={visible ? "text" : "password"} />
    </div>
  );
}

function FieldInput({
  id,
  hint,
  error,
  onChange,
  ...input
}: Omit<FieldProps, "label"> & { id: string }) {
  const note = error ?? hint;
  return (
    <>
      <input
        {...input}
        id={id}
        onChange={(event) => onChange(event.target.value)}
        aria-required="true"
        aria-invalid={error !== undefined}
        aria-describedby={note ? `${id}-note` : undefined}
      />
      {note && (
        <p id={`${id}-note`} className={error ? "field-error" : "field-hint"}>
          {note}
        </p>
      )}
    </>
  );
}
