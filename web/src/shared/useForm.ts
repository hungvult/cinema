import {
  useCallback,
  useEffect,
  useRef,
  useState,
  type SubmitEvent,
} from "react";
import { flushSync } from "react-dom";
import { ApiError, errorMessage, isApiError } from "./api";

type Values<F extends string> = Record<F, string>;
export type Errors<F extends string> = Partial<Record<F, string>>;

interface Options<F extends string> {
  /** In the order they appear on screen. */
  fields: readonly F[];
  validate: (values: Values<F>) => Errors<F>;
  submit: (values: Values<F>) => Promise<void>;
  /** The server counts attempts per value of this field, so a new value may go ahead. */
  attemptsPer?: F;
}

export function useForm<F extends string>({
  fields,
  validate,
  submit,
  attemptsPer,
}: Options<F>) {
  const form = useRef<HTMLFormElement>(null);
  const [values, setValues] = useState(
    () => Object.fromEntries(fields.map((name) => [name, ""])) as Values<F>,
  );
  // What is typed now, for code that runs after a request.
  const latest = useRef(values);
  const [errors, setErrors] = useState<Errors<F>>({});
  const [alert, setAlert] = useState<string | null>(null);
  const [pending, setPending] = useState(false);
  const [waitSeconds, setWaitSeconds] = useState<number | null>(null);

  function stopWaiting() {
    setWaitSeconds(null);
    setAlert(null);
  }

  useEffect(() => {
    if (waitSeconds === null) return;
    const timer = setTimeout(stopWaiting, waitSeconds * 1000);
    return () => clearTimeout(timer);
  }, [waitSeconds]);

  const focus = useCallback((name: F) => {
    form.current?.querySelector<HTMLInputElement>(`[name="${name}"]`)?.focus();
  }, []);

  function showFieldErrors(next: Errors<F>) {
    // Render first, so the message is already linked when the field gets focus.
    flushSync(() => setErrors(next));
    const first = fields.find((name) => next[name]);
    if (first) focus(first);
  }

  function showFailure(error: unknown) {
    if (isApiError(error, "TOO_MANY_ATTEMPTS")) {
      const changed =
        attemptsPer && latest.current[attemptsPer] !== values[attemptsPer];
      if (changed) return;
      setWaitSeconds(error.retryAfterSeconds);
      setAlert(tooManyAttempts(error.retryAfterSeconds));
      return;
    }
    const known =
      error instanceof ApiError ? pickFieldErrors(error, fields) : {};
    if (Object.keys(known).length > 0) showFieldErrors(known);
    else setAlert(errorMessage(error));
  }

  async function run() {
    setAlert(null);
    const invalid = validate(values);
    showFieldErrors(invalid);
    if (Object.keys(invalid).length > 0) return;

    setPending(true);
    try {
      await submit(values);
    } catch (error) {
      showFailure(error);
    } finally {
      setPending(false);
    }
  }

  return {
    alert,
    pending,
    disabled: pending || waitSeconds !== null,
    focus,
    formProps: {
      ref: form,
      noValidate: true,
      onSubmit(event: SubmitEvent<HTMLFormElement>) {
        event.preventDefault();
        void run();
      },
    },
    fieldProps(name: F) {
      return {
        name,
        value: values[name],
        error: errors[name],
        onChange(value: string) {
          latest.current = { ...latest.current, [name]: value };
          setValues(latest.current);
          if (name === attemptsPer) stopWaiting();
          setErrors((current) => ({ ...current, [name]: undefined }));
        },
      };
    },
  };
}

function pickFieldErrors<F extends string>(
  error: ApiError,
  fields: readonly F[],
): Errors<F> {
  const picked: Errors<F> = {};
  for (const name of fields) {
    const match = error.fieldErrors.find((item) => item.field === name);
    if (match) picked[name] = match.message;
  }
  return picked;
}

function tooManyAttempts(seconds: number | null): string {
  if (seconds === null)
    return "Bạn đã thử quá nhiều lần. Hãy thử lại sau ít phút.";
  const wait =
    seconds < 60
      ? `${Math.ceil(seconds)} giây`
      : `${Math.ceil(seconds / 60)} phút`;
  return `Bạn đã thử quá nhiều lần. Hãy thử lại sau ${wait}.`;
}
