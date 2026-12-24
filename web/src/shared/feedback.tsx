import type { ReactNode } from "react";

export function Alert({ children }: { children: ReactNode }) {
  return (
    <p className="alert" role="alert">
      {children}
    </p>
  );
}

export function Loading({ children }: { children: ReactNode }) {
  return (
    <p className="loading" role="status">
      {children}
    </p>
  );
}

export function LoadError({
  message,
  onRetry,
}: {
  message: string;
  onRetry: () => void;
}) {
  return (
    <div className="load-error">
      <Alert>{message}</Alert>
      <button type="button" className="button" onClick={onRetry}>
        Thử lại
      </button>
    </div>
  );
}
