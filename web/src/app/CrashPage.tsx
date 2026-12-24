/** Shown when rendering fails, in place of the router's English default. */
export function CrashPage() {
  return (
    <main className="page">
      <h1>Trang gặp lỗi</h1>
      <p>Hãy tải lại trang để tiếp tục.</p>
      <button
        type="button"
        className="button"
        onClick={() => window.location.reload()}
      >
        Tải lại trang
      </button>
    </main>
  );
}
