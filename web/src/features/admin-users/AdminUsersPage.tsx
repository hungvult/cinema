import { useCallback, useEffect, useRef, useState } from "react";
import { flushSync } from "react-dom";
import { Link, useNavigate, useSearchParams } from "react-router";
import { apiGet, errorMessage, isApiError } from "../../shared/api";
import { LoadError, Loading } from "../../shared/feedback";
import { PageHeading } from "../../shared/PageHeading";
import type { Page, User } from "../../shared/types";
import { useAuth } from "../auth/authContext";
import { NewStaffForm } from "./NewStaffForm";
import { UserTable } from "./UserTable";

const PAGE_SIZE = 20;

export function AdminUsersPage() {
  const { state } = useAuth();
  const [refused, setRefused] = useState(false);
  const refuse = useCallback(() => setRefused(true), []);

  if (refused || state.status !== "user" || state.user.role !== "ADMIN")
    return <NoPermission />;
  return <UserAdministration onForbidden={refuse} />;
}

function NoPermission() {
  return (
    <div className="page">
      <PageHeading title="Bạn không có quyền xem trang này" />
      <p>Chỉ quản trị viên mới quản lý được tài khoản.</p>
      <p>
        <Link to="/">Về trang chủ</Link>
      </p>
    </div>
  );
}

function UserAdministration({ onForbidden }: { onForbidden: () => void }) {
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const pageNumber = readPageNumber(params.get("page"));
  const { result, reload } = useUserPage(pageNumber, onForbidden);

  const openButton = useRef<HTMLButtonElement>(null);
  const [formOpen, setFormOpen] = useState(false);
  const [createdName, setCreatedName] = useState<string | null>(null);

  function closeForm() {
    // Render first: the button exists only while the form is closed.
    flushSync(() => setFormOpen(false));
    openButton.current?.focus();
  }

  function handleCreated(user: User) {
    closeForm();
    setCreatedName(user.name);
    // The newest account is on the first page.
    if (pageNumber === 1) reload();
    else void navigate("/admin/users");
  }

  return (
    <div className="page">
      <div className="page-top">
        <PageHeading title="Tài khoản" />
        {!formOpen && (
          <button
            ref={openButton}
            type="button"
            className="button button-primary"
            onClick={() => {
              setCreatedName(null);
              setFormOpen(true);
            }}
          >
            Tạo tài khoản nhân viên
          </button>
        )}
      </div>

      <div role="status">
        {createdName !== null && (
          <p className="notice">Đã tạo tài khoản cho {createdName}.</p>
        )}
      </div>

      {formOpen && (
        <NewStaffForm
          onCreated={handleCreated}
          onCancel={closeForm}
          onForbidden={onForbidden}
        />
      )}

      {result === null && <Loading>Đang tải danh sách…</Loading>}
      {result?.error !== undefined && (
        <LoadError message={errorMessage(result.error)} onRetry={reload} />
      )}
      {result?.data && <UserList data={result.data} pageNumber={pageNumber} />}
    </div>
  );
}

function UserList({
  data,
  pageNumber,
}: {
  data: Page<User>;
  pageNumber: number;
}) {
  if (data.items.length === 0) {
    return data.totalItems > 0 ? (
      <p>
        Trang này không có tài khoản nào.{" "}
        <Link to="/admin/users">Về trang đầu</Link>
      </p>
    ) : (
      <p>Chưa có tài khoản nào.</p>
    );
  }
  return (
    <>
      <UserTable users={data.items} />
      <nav className="pagination" aria-label="Phân trang">
        {pageNumber > 1 && (
          <Link to={`?page=${pageNumber - 1}`}>Trang trước</Link>
        )}
        <span>
          Trang {pageNumber}/{data.totalPages}
        </span>
        {pageNumber < data.totalPages && (
          <Link to={`?page=${pageNumber + 1}`}>Trang sau</Link>
        )}
        <span className="pagination-total">{data.totalItems} tài khoản</span>
      </nav>
    </>
  );
}

interface Result {
  key: string;
  data?: Page<User>;
  error?: unknown;
}

/** `result` is null while the requested page is loading. */
function useUserPage(pageNumber: number, onForbidden: () => void) {
  const { withSession } = useAuth();
  const [attempt, setAttempt] = useState(0);
  const [result, setResult] = useState<Result | null>(null);
  const key = `${pageNumber}/${attempt}`;

  useEffect(() => {
    let active = true;
    const query = new URLSearchParams({
      page: `${pageNumber - 1}`,
      size: `${PAGE_SIZE}`,
    });
    withSession(() =>
      apiGet<Page<User>>(`/api/admin/users?${query.toString()}`),
    ).then(
      (data) => {
        if (active) setResult({ key, data });
      },
      (error: unknown) => {
        if (!active) return;
        if (isApiError(error, "FORBIDDEN")) onForbidden();
        else setResult({ key, error });
      },
    );
    return () => {
      active = false;
    };
  }, [key, pageNumber, withSession, onForbidden]);

  return {
    result: result?.key === key ? result : null,
    reload: () => setAttempt((current) => current + 1),
  };
}

/** The address counts pages from 1, the API from 0. */
function readPageNumber(value: string | null): number {
  return value !== null && /^[1-9]\d{0,8}$/.test(value) ? Number(value) : 1;
}
