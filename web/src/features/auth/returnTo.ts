const GUEST_PAGES = ["/login", "/register"];

/** Accepts only a path inside this app, so a crafted link cannot send people elsewhere. */
export function safeReturnTo(value: string | null): string | null {
  if (!value?.startsWith("/") || !URL.canParse(value, window.location.origin))
    return null;

  const url = new URL(value, window.location.origin);
  if (url.origin !== window.location.origin || url.pathname.startsWith("//"))
    return null;
  if (GUEST_PAGES.includes(url.pathname)) return null;
  return url.pathname + url.search + url.hash;
}

export function loginPath(returnTo: string): string {
  return `/login?${new URLSearchParams({ next: returnTo }).toString()}`;
}
