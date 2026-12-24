import { Link } from "react-router";
import { PageHeading } from "../shared/PageHeading";

export function NotFoundPage() {
  return (
    <div className="page">
      <PageHeading title="Không tìm thấy trang" />
      <p>Địa chỉ này không có trong hệ thống.</p>
      <p>
        <Link to="/">Về trang chủ</Link>
      </p>
    </div>
  );
}
