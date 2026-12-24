import { useEffect, useRef } from "react";
import { useLocation } from "react-router";

/**
 * Sets the document title. After a navigation inside the app it also takes
 * focus, so screen readers announce the new page and the view starts at the top.
 */
export function PageHeading({ title }: { title: string }) {
  const heading = useRef<HTMLHeadingElement>(null);
  const { key } = useLocation();

  useEffect(() => {
    document.title = `${title} | Rạp phim`;
  }, [title]);

  useEffect(() => {
    if (key !== "default") heading.current?.focus();
  }, [key]);

  return (
    <h1 ref={heading} tabIndex={-1}>
      {title}
    </h1>
  );
}
