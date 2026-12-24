import type { ReactNode } from "react";

/** Content beside a seat plan of the hall. On narrow screens the plan is a band above it. */
export function HallLayout({ children }: { children: ReactNode }) {
  return (
    <div className="hall">
      <div className="hall-plan" aria-hidden="true">
        <SeatPlan />
      </div>
      <div className="hall-content">{children}</div>
    </div>
  );
}

const ROWS = 7;
const SEATS = 10;
const AISLE_AFTER = 5;
const YOUR_SEAT = { row: 5, seat: 6 };

function SeatPlan() {
  const seats = [];
  for (let row = 0; row < ROWS; row++) {
    for (let seat = 0; seat < SEATS; seat++) {
      const x = 32 + seat * 32 + (seat >= AISLE_AFTER ? 24 : 0);
      const fromCenter = (x + 12 - 200) / 200;
      // Rows curve towards the screen at both ends.
      const y = 96 + row * 40 - 18 * fromCenter ** 2;
      const isYours = row === YOUR_SEAT.row && seat === YOUR_SEAT.seat;
      seats.push(
        <path
          key={`${row}-${seat}`}
          className={isYours ? "seat seat-yours" : "seat"}
          d="M0 24V9a9 9 0 0 1 9-9h6a9 9 0 0 1 9 9v15z"
          transform={`translate(${x} ${y.toFixed(1)})`}
        />,
      );
    }
  }
  return (
    <svg viewBox="0 0 400 380" preserveAspectRatio="xMidYMax slice">
      <path className="screen" d="M40 26Q200 50 360 26" />
      {seats}
    </svg>
  );
}
