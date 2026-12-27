import type { Action, Transaction, TransactionKind } from "./types.ts";

export const statusLabels: Record<string, string> = {
  AVAILABLE: "공유 가능",
  HIDDEN: "공유 숨김",
  REQUESTED: "승인 대기",
  APPROVED: "인수 대기",
  LOANED: "대여 중",
  PENDING_LOAN: "인수 대기",
  PENDING_RETURN: "반납 확인 중",
  PENDING_GIVEAWAY: "나눔 진행 중",
  RETURNED: "반납 완료",
  CANCELED: "취소됨",
  CANCELLED: "취소됨",
  REJECTED: "거절됨",
  EXPIRED: "기한 만료",
  PREOCCUPIED: "다른 신청 승인",
  DELIVERED: "수령 확인 대기",
  COMPLETED: "나눔 완료",
  CLOSED: "마감됨",
};
export const label = (status: string) => statusLabels[status] ?? status;
export const expired = (date?: string, now = Date.now()) =>
  !!date && new Date(date).getTime() <= now;
export function actions(
  kind: TransactionKind,
  t: Transaction,
  actor: number,
  now = Date.now(),
): Action[] {
  const owner = (t.ownerId ?? t.giverId) === actor;
  const borrower = (t.applicantId ?? t.borrowerId ?? t.receiverId) === actor;
  if (!owner && !borrower) return [];
  if (kind === "application") {
    if (t.status !== "REQUESTED" || expired(t.expiresAt, now)) return [];
    return owner
      ? [
          { key: "APPROVE_LOAN", label: "대여 승인" },
          { key: "REJECT_LOAN", label: "거절", danger: true },
        ]
      : [{ key: "CANCEL_LOAN", label: "신청 취소", danger: true }];
  }
  if (kind === "giveaway") {
    if (t.status === "REQUESTED")
      return owner
        ? [
            { key: "APPROVE", label: "나눔 승인" },
            { key: "REJECT", label: "거절", danger: true },
          ]
        : [{ key: "CANCEL", label: "신청 취소", danger: true }];
    if (t.status === "APPROVED")
      return owner
        ? [
            ...(t.meetingConfirmed
              ? [{ key: "DELIVERY", label: "전달 완료" }]
              : []),
            { key: "CANCEL", label: "취소", danger: true },
          ]
        : [{ key: "CANCEL", label: "취소", danger: true }];
    if (t.status === "DELIVERED" && borrower)
      return [{ key: "COMPLETION", label: "수령 완료" }];
    return [];
  }
  if (
    t.status === "APPROVED" &&
    t.pickupExpiresAt &&
    !expired(t.pickupExpiresAt, now)
  )
    return [
      ...(!owner && t.meetingConfirmed
        ? [{ key: "CONFIRM_LOAN", label: "책 인수 완료" }]
        : []),
      { key: "CANCEL_APPROVED_LOAN", label: "인수 전 거래 취소", danger: true },
    ];
  // Contract API does not expose PENDING_RETURN. Server checks return eligibility.
  if (t.status === "LOANED")
    return owner
      ? !t.bookStatus || t.bookStatus === "PENDING_RETURN"
        ? [{ key: "CONFIRM_RETURN", label: "반납 확인" }]
        : []
      : [
          ...(!t.bookStatus || t.bookStatus === "LOANED"
            ? [{ key: "REQUEST_RETURN", label: "반납 신청" }]
            : []),
          ...(!t.bookStatus || t.bookStatus === "PENDING_RETURN"
            ? [{ key: "CANCEL_RETURN", label: "반납 신청 취소", danger: true }]
            : []),
          ...(!expired(t.dueDate, now) &&
          (t.extensionCount ?? 0) === 0 &&
          (!t.bookStatus || t.bookStatus === "LOANED")
            ? [{ key: "EXTEND", label: "기간 연장" }]
            : []),
        ];
  return [];
}
export function canSeeLocation(
  kind: TransactionKind,
  t: Transaction,
  now = Date.now(),
) {
  return kind === "loan"
    ? t.status === "LOANED" ||
        (t.status === "APPROVED" &&
          !!t.pickupExpiresAt &&
          !expired(t.pickupExpiresAt, now))
    : kind === "giveaway" && ["APPROVED", "DELIVERED"].includes(t.status);
}
export function coordinates(lat: string, lon: string) {
  const a = Number(lat),
    b = Number(lon);
  if (
    !lat.trim() ||
    !lon.trim() ||
    !Number.isFinite(a) ||
    !Number.isFinite(b) ||
    Math.abs(a) > 90 ||
    Math.abs(b) > 180
  )
    throw new Error("올바른 위도(-90~90)와 경도(-180~180)를 입력해 주세요.");
  return { lat: a, lon: b };
}
export function integer(value: string, min: number, max: number) {
  const n = Number(value);
  if (!value.trim() || !Number.isInteger(n) || n < min || n > max)
    throw new Error(`${min}~${max} 사이의 정수를 입력해 주세요.`);
  return n;
}
